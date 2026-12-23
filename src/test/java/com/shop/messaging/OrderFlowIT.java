package com.shop.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.support.AbstractMessagingTest;
import com.shop.support.BuyerClient;
import com.shop.support.FakeRazorpay;
import com.shop.support.ShopFixtures;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.test.web.servlet.MockMvc;

/** Orders placed and paid over HTTP, followed through outbox, Kafka, notifications and the live channels. */
class OrderFlowIT extends AbstractMessagingTest {

  @Autowired MockMvc mvc;
  @Autowired ShopFixtures fixtures;
  @Autowired RedisConnectionFactory redis;

  private final List<String> live = new CopyOnWriteArrayList<>();
  private RedisMessageListenerContainer channels;
  private TestShop shop;
  private BuyerClient buyer;
  private long shirt;

  @BeforeEach
  void listenAsTheBuyer() {
    shop = TestShops.create();
    buyer = BuyerClient.as(mvc, shop, "CUSTOMER");
    shirt = fixtures.variant(shop, "499.50", 5);
    channels = new RedisMessageListenerContainer();
    channels.setConnectionFactory(redis);
    channels.addMessageListener((message, pattern) -> live.add(new String(message.getBody(), StandardCharsets.UTF_8)),
        new PatternTopic("live:t:" + shop.id() + ":user:" + buyer.subject()));
    channels.afterPropertiesSet();
    channels.start();
  }

  @AfterEach
  void stopListening() throws Exception {
    channels.destroy();
  }

  private void webhook(String event, String payment) throws Exception {
    String body = FakeRazorpay.webhook(event, payment);
    mvc.perform(post("/api/payments/webhooks/" + shop.slug() + "/razorpay")
        .header("X-Razorpay-Signature", FakeRazorpay.sign(body, WEBHOOK_SECRET)).content(body))
        .andExpect(status().isNoContent());
  }

  private void awaitNotifications(String... newestFirst) {
    await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
      List<String> titles = BuyerClient.read(buyer.get("/api/notifications"), "$.data.items[*].title");
      assertThat(titles).containsExactly(newestFirst);
    });
  }

  private void awaitLive(String... parts) {
    await().atMost(Duration.ofSeconds(30)).untilAsserted(
        () -> assertThat(live).anySatisfy(m -> assertThat(m).contains(parts)));
  }

  @Test
  void aDeclinedThenPaidOrderReachesTheBuyer() throws Exception {
    long order = buyer.placeOrder(shirt, 1);
    awaitLive("\"type\":\"order\"", "\"id\":\"" + order + "\"", "PENDING_PAYMENT");
    String ref = BuyerClient.read(buyer.pay(order, "RAZORPAY").andExpect(status().isOk()), "$.data.gatewayRef");
    String declined = "A payment attempt for order #" + order + " was declined. You can still try again";
    String confirmed = "Order #" + order + " is confirmed";

    webhook("payment.failed", FakeRazorpay.payment("pay_" + UUID.randomUUID(), ref, "failed", 49950, "INR"));
    awaitNotifications(declined);
    buyer.get("/api/orders/" + order).andExpect(jsonPath("$.data.status").value("PENDING_PAYMENT"));

    webhook("payment.captured", FakeRazorpay.payment("pay_" + UUID.randomUUID(), ref, "captured", 49950, "INR"));
    awaitNotifications(confirmed, declined);
    awaitLive("\"type\":\"order\"", "\"id\":\"" + order + "\"", "\"PAID\"");
    awaitLive("\"type\":\"notification\"", declined);
    awaitLive("\"type\":\"notification\"", confirmed, "/orders/" + order);

    await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ShopFixtures.<List<String>>database(
        db -> db.queryForList("SELECT DISTINCT event_type FROM outbox_events WHERE tenant_id = ? AND published_at IS NOT NULL",
            String.class, shop.id().value())))
        .contains("OrderStatusChangedEvent", "PaymentFailedEvent", "PaymentCapturedEvent", "NotificationCreatedEvent"));
  }

  @Test
  void cashOnDeliveryIsConfirmedWithoutClaimingThatMoneyArrived() throws Exception {
    long order = buyer.placeOrder(shirt, 1);
    buyer.pay(order, "COD").andExpect(status().isOk());

    awaitNotifications("Order #" + order + " is confirmed");
    awaitLive("\"type\":\"order\"", "\"PAID\"");
    assertThat(ShopFixtures.<Integer>database(db -> db.queryForObject(
        "SELECT count(*) FROM outbox_events WHERE tenant_id = ? AND event_type = 'PaymentCapturedEvent'",
        Integer.class, shop.id().value()))).as("no money yet").isZero();
  }
}
