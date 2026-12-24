package com.shop.payment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.support.AbstractIntegrationTest;
import com.shop.support.BuyerClient;
import com.shop.support.FakeRazorpay;
import com.shop.support.ShopFixtures;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class PaymentIT extends AbstractIntegrationTest {

  private static final String WEBHOOK_SECRET = UUID.randomUUID().toString();
  private static final FakeRazorpay RAZORPAY = new FakeRazorpay();

  @Autowired MockMvc mvc;
  @Autowired ShopFixtures fixtures;
  @Autowired PaymentJobs jobs;
  private TestShop shop;
  private BuyerClient buyer;
  private BuyerClient seller;
  private long shirt;

  @DynamicPropertySource
  static void razorpay(DynamicPropertyRegistry registry) {
    registry.add("app.payments.razorpay.base-url", RAZORPAY::url);
    registry.add("app.payments.razorpay.key-id", () -> "test-key");
    registry.add("app.payments.razorpay.key-secret", () -> UUID.randomUUID().toString());
    registry.add("app.payments.razorpay.webhook-secret", () -> WEBHOOK_SECRET);
  }

  @AfterAll
  static void stop() {
    RAZORPAY.close();
  }

  @BeforeEach
  void newShop() {
    RAZORPAY.down = false;
    shop = TestShops.create();
    buyer = BuyerClient.as(mvc, shop, "CUSTOMER");
    seller = BuyerClient.as(mvc, shop, "SHOP_ADMIN");
    shirt = fixtures.variant(shop, "499.50", 5);
  }

  private ResultActions deliver(TestShop to, String body, String signature) throws Exception {
    return mvc.perform(post("/api/payments/webhooks/" + to.slug() + "/razorpay")
        .header("X-Razorpay-Signature", signature).content(body));
  }

  private void deliver(String event, String payment) throws Exception {
    String body = FakeRazorpay.webhook(event, payment);
    deliver(shop, body, FakeRazorpay.sign(body, WEBHOOK_SECRET)).andExpect(status().isNoContent());
  }

  private String startOnline(long order) throws Exception {
    return BuyerClient.read(buyer.pay(order, "RAZORPAY").andExpect(status().isOk()), "$.data.gatewayRef");
  }

  private void assertOrder(long order, String status) throws Exception {
    buyer.get("/api/orders/" + order).andExpect(jsonPath("$.data.status").value(status));
  }

  private static String paymentStatus(long order) {
    return ShopFixtures.database(db ->
        db.queryForObject("SELECT string_agg(status, ',' ORDER BY id) FROM payments WHERE order_id = ?", String.class, order));
  }

  private static String newId() {
    return "pay_" + UUID.randomUUID();
  }

  @Test
  void cashOnDeliveryConfirmsNowAndIsCollectedAtTheDoor() throws Exception {
    long order = buyer.placeOrder(shirt, 2);
    long first = ((Number) BuyerClient.read(buyer.pay(order, "COD").andExpect(status().isOk())
        .andExpect(jsonPath("$.data.amountMinor").value(99900)), "$.data.paymentId")).longValue();
    buyer.pay(order, "COD").andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentId").value(first));
    buyer.get("/api/orders/" + order).andExpect(jsonPath("$.data.status").value("PAID"))
        .andExpect(jsonPath("$.data.paymentMethod").value("COD"));
    assertThat(paymentStatus(order)).isEqualTo("PENDING");

    String url = "/api/admin/orders/" + order + "/status";
    seller.call(PATCH, url, "{\"status\":\"SHIPPED\"}");
    seller.call(PATCH, url, "{\"status\":\"DELIVERED\"}").andExpect(status().isOk());
    assertThat(paymentStatus(order)).isEqualTo("CAPTURED");
    seller.call(PATCH, url, "{\"status\":\"REFUNDED\"}").andExpect(status().isOk());
    assertThat(paymentStatus(order)).isEqualTo("REFUNDED");
    assertThat(fixtures.available(shop, shirt)).as("the seller restocks returned goods").isEqualTo(3);
  }

  @Test
  void aCashOrderCalledOffBeforeDeliveryIsCancelledNotRefunded() throws Exception {
    long order = buyer.placeOrder(shirt, 2);
    buyer.pay(order, "COD").andExpect(status().isOk());
    buyer.call(POST, "/api/orders/" + order + "/cancel", null).andExpect(status().isUnprocessableEntity());
    String url = "/api/admin/orders/" + order + "/status";
    seller.call(PATCH, url, "{\"status\":\"REFUNDED\"}").andExpect(status().isUnprocessableEntity());
    assertThat(fixtures.available(shop, shirt)).isEqualTo(3);

    seller.call(PATCH, url, "{\"status\":\"CANCELLED\"}").andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("CANCELLED"));
    assertThat(paymentStatus(order)).isEqualTo("FAILED");
    assertThat(fixtures.available(shop, shirt)).isEqualTo(5);
    seller.call(PATCH, url, "{\"status\":\"CANCELLED\"}").andExpect(status().isUnprocessableEntity());
    assertThat(fixtures.available(shop, shirt)).isEqualTo(5);
  }

  @Test
  void deliveredGoodsGoBackOnSaleWhenTheSellerSaysSo() throws Exception {
    long order = buyer.placeOrder(shirt, 2);
    buyer.pay(order, "COD").andExpect(status().isOk());
    String url = "/api/admin/orders/" + order + "/status";
    seller.call(PATCH, url, "{\"status\":\"SHIPPED\"}");
    seller.call(PATCH, url, "{\"status\":\"DELIVERED\"}").andExpect(status().isOk());
    seller.call(PATCH, url, "{\"status\":\"REFUNDED\",\"restock\":true}").andExpect(status().isOk());
    assertThat(fixtures.available(shop, shirt)).isEqualTo(5);
  }

  @Test
  void aSignedWebhookPaysTheOrderOnce() throws Exception {
    buyer.get("/api/payments/methods").andExpect(jsonPath("$.data[0]").value("COD"))
        .andExpect(jsonPath("$.data[1]").value("RAZORPAY"));
    long order = buyer.placeOrder(shirt, 1);
    String ref = BuyerClient.read(buyer.pay(order, "RAZORPAY").andExpect(status().isOk())
        .andExpect(jsonPath("$.data.publicKey").value("test-key"))
        .andExpect(jsonPath("$.data.amountMinor").value(49950))
        .andExpect(jsonPath("$.data.currency").value("INR")), "$.data.gatewayRef");
    assertThat(startOnline(order)).as("a second click reuses the attempt").isEqualTo(ref);
    assertThat(RAZORPAY.orders).anySatisfy(o -> assertThat(o.path("amount").asLong()).isEqualTo(49950));
    assertThat(RAZORPAY.logins).allMatch(l -> l.startsWith("Basic "));

    String paid = FakeRazorpay.payment(newId(), ref, "captured", 49950, "INR");
    try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
      var calls = IntStream.range(0, 4).mapToObj(i -> exec.submit(() -> {
        deliver("payment.captured", paid);
        return null;
      })).toList();
      for (var call : calls) {
        call.get();
      }
    }
    assertOrder(order, "PAID");
    assertThat(paymentStatus(order)).isEqualTo("CAPTURED");
    deliver("payment.failed", paid);
    deliver("order.paid", paid);
    assertOrder(order, "PAID");
  }

  @Test
  void forgedAndMisdirectedWebhooksChangeNothing() throws Exception {
    long order = buyer.placeOrder(shirt, 1);
    String body = FakeRazorpay.webhook("payment.captured",
        FakeRazorpay.payment(newId(), startOnline(order), "captured", 49950, "INR"));
    deliver(shop, body, FakeRazorpay.sign(body, "guess")).andExpect(status().isUnauthorized());
    deliver(shop, body + " ", FakeRazorpay.sign(body, WEBHOOK_SECRET)).andExpect(status().isUnauthorized());
    mvc.perform(post("/api/payments/webhooks/" + shop.slug() + "/razorpay").content(body))
        .andExpect(status().isUnauthorized());
    deliver(TestShops.create(), body, FakeRazorpay.sign(body, WEBHOOK_SECRET)).andExpect(status().isNoContent());
    mvc.perform(post("/api/payments/webhooks/nobody/razorpay").content(body)).andExpect(status().isNotFound());
    String huge = "x".repeat(256 * 1024 + 1);
    deliver(shop, huge, FakeRazorpay.sign(huge, WEBHOOK_SECRET)).andExpect(status().isUnprocessableEntity());
    String noJson = "not json";
    deliver(shop, noJson, FakeRazorpay.sign(noJson, WEBHOOK_SECRET)).andExpect(status().isUnprocessableEntity());
    assertOrder(order, "PENDING_PAYMENT");
  }

  @Test
  void aWrongAmountOrCurrencyIsRecordedAndNeverAccepted() throws Exception {
    long cheap = buyer.placeOrder(shirt, 1);
    deliver("payment.captured", FakeRazorpay.payment(newId(), startOnline(cheap), "captured", 100, "INR"));
    long foreign = buyer.placeOrder(shirt, 1);
    deliver("payment.captured", FakeRazorpay.payment(newId(), startOnline(foreign), "captured", 49950, "USD"));

    assertOrder(cheap, "PENDING_PAYMENT");
    assertOrder(foreign, "PENDING_PAYMENT");
    assertThat(paymentStatus(cheap)).isEqualTo("MISMATCH");
    assertThat(paymentStatus(foreign)).isEqualTo("MISMATCH");
  }

  @Test
  void aDeclinedAttemptLeavesTheOrderPayable() throws Exception {
    long order = buyer.placeOrder(shirt, 1);
    String ref = startOnline(order);
    deliver("payment.failed", FakeRazorpay.payment(newId(), ref, "failed", 49950, "INR"));
    assertOrder(order, "PENDING_PAYMENT");
    assertThat(startOnline(order)).isEqualTo(ref);

    deliver("payment.captured", FakeRazorpay.payment(newId(), ref, "captured", 49950, "INR"));
    assertOrder(order, "PAID");
    assertThat(paymentStatus(order)).isEqualTo("CAPTURED");
  }

  @Test
  void moneyArrivingAfterTheOrderWasCancelledIsRefundedOnce() throws Exception {
    long order = buyer.placeOrder(shirt, 1);
    String ref = startOnline(order);
    buyer.call(POST, "/api/orders/" + order + "/cancel", null).andExpect(status().isOk());
    assertOrder(order, "CANCELLED");
    assertThat(fixtures.available(shop, shirt)).isEqualTo(5);

    String late = newId();
    deliver("payment.captured", FakeRazorpay.payment(late, ref, "captured", 49950, "INR"));
    assertThat(paymentStatus(order)).isEqualTo("REFUND_PENDING");
    assertOrder(order, "CANCELLED");
    jobs.run();
    jobs.run();
    assertThat(paymentStatus(order)).isEqualTo("REFUNDED");
    assertThat(RAZORPAY.refunds).containsOnlyOnce(late + ":49950");
  }

  @Test
  void aSellersRefundGoesThroughTheGateway() throws Exception {
    long order = buyer.placeOrder(shirt, 1);
    String paymentId = newId();
    deliver("payment.captured", FakeRazorpay.payment(paymentId, startOnline(order), "captured", 49950, "INR"));
    seller.call(PATCH, "/api/admin/orders/" + order + "/status", "{\"status\":\"REFUNDED\"}")
        .andExpect(status().isOk());
    assertThat(fixtures.available(shop, shirt)).as("the goods never left").isEqualTo(5);

    RAZORPAY.refunds.add(paymentId + ":49950"); // an earlier attempt went through but its answer was lost
    jobs.run();
    assertThat(paymentStatus(order)).isEqualTo("REFUNDED");
    assertThat(RAZORPAY.refunds).containsOnlyOnce(paymentId + ":49950");
  }

  @Test
  void aLostWebhookIsFoundByPollingAndDeadAttemptsAreClosed() throws Exception {
    long paid = buyer.placeOrder(shirt, 1);
    String ref = startOnline(paid);
    RAZORPAY.payments.put(ref, FakeRazorpay.payment(newId(), ref, "captured", 49950, "INR"));
    long abandoned = buyer.placeOrder(shirt, 1);
    startOnline(abandoned);
    long fresh = buyer.placeOrder(shirt, 1);
    startOnline(fresh);
    age(paid, "11 minutes");
    age(abandoned, "25 hours");

    jobs.run();

    assertOrder(paid, "PAID");
    assertThat(paymentStatus(abandoned)).isEqualTo("FAILED");
    assertThat(paymentStatus(fresh)).isEqualTo("PENDING");
  }

  private static void age(long order, String by) {
    ShopFixtures.database(db -> db.update(
        "UPDATE payments SET created_at = now() - ?::interval WHERE order_id = ?", by, order));
  }

  @Test
  void aGatewayFailureLeavesTheOrderPayable() throws Exception {
    long order = buyer.placeOrder(shirt, 1);
    RAZORPAY.down = true;
    buyer.pay(order, "RAZORPAY").andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("PAYMENT_FAILED"));
    RAZORPAY.down = false;
    startOnline(order);
    assertThat(paymentStatus(order)).as("the same attempt is continued").isEqualTo("PENDING");

    BuyerClient.as(mvc, shop, "CUSTOMER").pay(order, "RAZORPAY").andExpect(status().isNotFound());
    buyer.call(POST, "/api/orders/" + order + "/cancel", null);
    buyer.pay(order, "RAZORPAY").andExpect(status().isUnprocessableEntity());
  }
}
