package com.shop.order.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.inventory.application.ReservationExpiryJob;
import com.shop.support.AbstractIntegrationTest;
import com.shop.support.BuyerClient;
import com.shop.support.ShopFixtures;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import java.util.HashSet;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

class OrderIT extends AbstractIntegrationTest {

  @Autowired MockMvc mvc;
  @Autowired ShopFixtures fixtures;
  @Autowired ReservationExpiryJob expiry;
  private TestShop shop;
  private BuyerClient buyer;
  private BuyerClient seller;

  @BeforeEach
  void newBuyer() {
    shop = TestShops.create();
    buyer = BuyerClient.as(mvc, shop, "CUSTOMER");
    seller = BuyerClient.as(mvc, shop, "SHOP_ADMIN");
  }

  @Test
  void checkoutTurnsTheCartIntoAnOrderAtServerPrices() throws Exception {
    long shirt = fixtures.variant(shop, "499.50", 10);
    long mug = fixtures.variant(shop, "199.00", 5);
    buyer.addToCart(shirt, 2);
    buyer.addToCart(mug, 1);
    long id = BuyerClient.id(buyer.checkout("key-1").andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.status").value("PENDING_PAYMENT"))
        .andExpect(jsonPath("$.data.total").value(1198.0))
        .andExpect(jsonPath("$.data.currency").value("INR"))
        .andExpect(jsonPath("$.data.lines.length()").value(2))
        .andExpect(jsonPath("$.data.shippingAddress.city").value("Bengaluru"))
        .andExpect(jsonPath("$.data.customerEmail").doesNotExist()));

    assertThat(fixtures.available(shop, shirt)).isEqualTo(8);
    buyer.get("/api/cart").andExpect(jsonPath("$.data.lines").isEmpty());

    ShopFixtures.database(db -> db.update("UPDATE product_variants SET price = 999 WHERE id = ?", shirt));
    buyer.get("/api/orders/" + id).andExpect(jsonPath("$.data.lines[0].unitPrice").value(499.5));
  }

  @Test
  void theSameKeyNeverCreatesASecondOrder() throws Exception {
    long shirt = fixtures.variant(shop, "499.00", 10);
    buyer.addToCart(shirt, 1);
    var ids = new HashSet<Long>();
    try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
      var calls = IntStream.range(0, 6).mapToObj(i -> exec.submit(() ->
          BuyerClient.id(buyer.checkout("double-click").andExpect(status().isCreated())))).toList();
      for (var call : calls) {
        ids.add(call.get());
      }
    }
    assertThat(ids).hasSize(1);
    buyer.addToCart(shirt, 1); // meant for the next order, so it must survive a late retry
    assertThat(BuyerClient.id(buyer.checkout("double-click"))).isIn(ids);
    buyer.get("/api/cart").andExpect(jsonPath("$.data.itemCount").value(1));
    assertThat(fixtures.available(shop, shirt)).isEqualTo(9);

    var neighbour = BuyerClient.as(mvc, shop, "CUSTOMER");
    neighbour.addToCart(shirt, 1);
    assertThat(BuyerClient.id(neighbour.checkout("double-click"))).as("keys belong to one buyer").isNotIn(ids);
  }

  @Test
  void aFailedCheckoutChangesNothing() throws Exception {
    long plenty = fixtures.variant(shop, "100.00", 10);
    long last = fixtures.variant(shop, "499.00", 1);
    buyer.addToCart(plenty, 1);
    buyer.addToCart(last, 1);
    BuyerClient.as(mvc, shop, "CUSTOMER").placeOrder(last, 1);

    buyer.checkout("late").andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
    assertThat(fixtures.available(shop, plenty)).isEqualTo(10);
    buyer.get("/api/cart").andExpect(jsonPath("$.data.lines.length()").value(2));
    buyer.get("/api/orders").andExpect(jsonPath("$.data").isEmpty());

    buyer.call(DELETE, "/api/cart/items/" + last, null).andExpect(status().isOk());
    ShopFixtures.database(db -> db.update("UPDATE product_variants SET active = false WHERE id = ?", plenty));
    buyer.checkout("late").andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.message").value("Cotton T-shirt is no longer available"));
  }

  @Test
  void checkoutIsValidated() throws Exception {
    buyer.checkout("empty").andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.message").value("The cart is empty"));
    mvc.perform(post("/api/orders/checkout").with(shop.here()).with(buyer.login())
        .contentType(MediaType.APPLICATION_JSON).content(BuyerClient.ADDRESS)).andExpect(status().isBadRequest());
    mvc.perform(post("/api/orders/checkout").with(shop.here()).with(buyer.login()).header("Idempotency-Key", "k")
        .contentType(MediaType.APPLICATION_JSON).content(BuyerClient.ADDRESS.replace("560001", "5600")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors[0].field").value("shippingAddress.pincode"));
    seller.checkout("k").andExpect(status().isForbidden());
  }

  @Test
  void historyIsPagedNewestFirstAndPrivate() throws Exception {
    long shirt = fixtures.variant(shop, "499.00", 10);
    long first = buyer.placeOrder(shirt, 1);
    long second = buyer.placeOrder(shirt, 1);
    long third = buyer.placeOrder(shirt, 1);

    var page = buyer.get("/api/orders?limit=2").andExpect(jsonPath("$.data.length()").value(2))
        .andExpect(jsonPath("$.data[0].id").value(third)).andExpect(jsonPath("$.data[1].id").value(second));
    String before = BuyerClient.read(page, "$.data[1].createdAt");
    buyer.get("/api/orders?limit=2&before=%s&beforeId=%d".formatted(before, second))
        .andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].id").value(first));

    var neighbour = BuyerClient.as(mvc, shop, "CUSTOMER");
    neighbour.get("/api/orders/" + first).andExpect(status().isNotFound());
    neighbour.call(POST, "/api/orders/" + first + "/cancel", null).andExpect(status().isNotFound());
    BuyerClient.as(mvc, TestShops.create(), "SHOP_ADMIN").get("/api/admin/orders/" + first)
        .andExpect(status().isNotFound());
  }

  @Test
  void cancellingReturnsTheStockOnce() throws Exception {
    long shirt = fixtures.variant(shop, "499.00", 3);
    long order = buyer.placeOrder(shirt, 2);
    assertThat(fixtures.available(shop, shirt)).isEqualTo(1);
    buyer.call(POST, "/api/orders/" + order + "/cancel", null).andExpect(jsonPath("$.data.status").value("CANCELLED"));
    buyer.call(POST, "/api/orders/" + order + "/cancel", null).andExpect(status().isUnprocessableEntity());
    assertThat(fixtures.available(shop, shirt)).isEqualTo(3);
  }

  @Test
  void onlyOverdueUnpaidOrdersExpire() throws Exception {
    long shirt = fixtures.variant(shop, "499.00", 5);
    long overdue = buyer.placeOrder(shirt, 1);
    long paid = buyer.placeOrder(shirt, 1);
    long recent = buyer.placeOrder(shirt, 1);
    buyer.pay(paid, "COD").andExpect(status().isOk());
    ShopFixtures.database(db -> db.update(
        "UPDATE stock_reservations SET expires_at = now() - interval '1 minute' WHERE order_id IN (?, ?)", overdue, paid));

    expiry.releaseExpired();

    buyer.get("/api/orders/" + overdue).andExpect(jsonPath("$.data.status").value("EXPIRED"));
    buyer.get("/api/orders/" + paid).andExpect(jsonPath("$.data.status").value("PAID"));
    buyer.get("/api/orders/" + recent).andExpect(jsonPath("$.data.status").value("PENDING_PAYMENT"));
    assertThat(fixtures.available(shop, shirt)).isEqualTo(3);
    buyer.pay(overdue, "COD").andExpect(status().isUnprocessableEntity());
  }

  @Test
  void sellerMovesOrdersForwardOnly() throws Exception {
    long shirt = fixtures.variant(shop, "499.00", 5);
    long order = buyer.placeOrder(shirt, 1);
    String url = "/api/admin/orders/" + order + "/status";
    seller.call(PATCH, url, "{\"status\":\"SHIPPED\"}").andExpect(status().isUnprocessableEntity());
    seller.call(PATCH, url, "{\"status\":\"PAID\"}").andExpect(status().isUnprocessableEntity());
    buyer.pay(order, "COD");
    var staff = BuyerClient.as(mvc, shop, "SHOP_STAFF");
    staff.call(PATCH, url, "{\"status\":\"SHIPPED\"}").andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("SHIPPED"))
        .andExpect(jsonPath("$.data.customerEmail").value(buyer.subject() + "@shop.test"));

    long other = buyer.placeOrder(shirt, 1);
    seller.get("/api/admin/orders").andExpect(jsonPath("$.data.totalItems").value(2))
        .andExpect(jsonPath("$.data.items[0].id").value(other));
    seller.get("/api/admin/orders?status=SHIPPED").andExpect(jsonPath("$.data.totalItems").value(1))
        .andExpect(jsonPath("$.data.items[0].id").value(order));
    buyer.get("/api/admin/orders").andExpect(status().isForbidden());
    staff.get("/api/admin/summary").andExpect(status().isForbidden());
  }

  @Test
  void summariesCountConfirmedOrdersByDay() throws Exception {
    fixtures.variant(shop, "80.00", 5);
    long shirt = fixtures.variant(shop, "500.00", 20);
    long today = buyer.placeOrder(shirt, 1);
    long twoDaysAgo = buyer.placeOrder(shirt, 3);
    buyer.placeOrder(shirt, 1);
    buyer.pay(today, "COD");
    buyer.pay(twoDaysAgo, "COD");
    ShopFixtures.database(db -> db.update(
        "UPDATE orders SET created_at = created_at - interval '2 days' WHERE id = ?", twoDaysAgo));

    seller.get("/api/admin/summary").andExpect(status().isOk())
        .andExpect(jsonPath("$.data.ordersToday").value(1))
        .andExpect(jsonPath("$.data.revenueToday").value(500.0))
        .andExpect(jsonPath("$.data.pendingOrders").value(1))
        .andExpect(jsonPath("$.data.lowStockVariants").value(1))
        .andExpect(jsonPath("$.data.revenueByDay.length()").value(14))
        .andExpect(jsonPath("$.data.revenueByDay[11].revenue").value(1500.0))
        .andExpect(jsonPath("$.data.revenueByDay[12].orders").value(0));

    var platform = TestShops.user(null, UUID.randomUUID(), "PLATFORM_ADMIN");
    var summary = mvc.perform(get("/api/platform/summary").with(platform)).andExpect(status().isOk());
    assertThat(BuyerClient.<Integer>read(summary, "$.data.ordersToday")).isPositive();
    assertThat(BuyerClient.<Number>read(summary, "$.data.revenueToday").doubleValue()).isGreaterThanOrEqualTo(500);
    assertThat(BuyerClient.<Integer>read(summary, "$.data.activeShops")).isPositive();
    mvc.perform(get("/api/platform/summary").with(seller.login())).andExpect(status().isForbidden());
  }
}
