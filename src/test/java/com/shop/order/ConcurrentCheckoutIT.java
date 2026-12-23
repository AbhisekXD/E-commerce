package com.shop.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.support.AbstractIntegrationTest;
import com.shop.support.BuyerClient;
import com.shop.support.ShopFixtures;
import com.shop.support.TestShops;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

class ConcurrentCheckoutIT extends AbstractIntegrationTest {

  private static final int BUYERS = 200;
  private static final int UNITS = 50;

  @Autowired MockMvc mvc;
  @Autowired ShopFixtures fixtures;
  @Autowired StringRedisTemplate redis;

  @Test
  void fiftyUnitsMakeExactlyFiftyOrders() throws Exception {
    var shop = TestShops.create();
    long item = fixtures.variant(shop, "999.00", UNITS);
    var buyers = IntStream.range(0, BUYERS).mapToObj(i -> BuyerClient.as(mvc, shop, "CUSTOMER")).toList();
    for (var buyer : buyers) {
      assertThat(buyer.addToCart(item, 1).andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    var start = new CountDownLatch(1);
    Map<Integer, Long> outcomes;
    try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
      var calls = buyers.stream().map(buyer -> exec.submit(() -> {
        start.await();
        int status = buyer.checkout("sale").andReturn().getResponse().getStatus();
        while (status == 503 || status == 429) { // busy: a client tries again with the same key
          Thread.sleep(1_000);
          status = buyer.checkout("sale").andReturn().getResponse().getStatus();
        }
        return status;
      })).toList();
      start.countDown();
      var statuses = new ArrayList<Integer>();
      for (var call : calls) {
        statuses.add(call.get());
      }
      outcomes = statuses.stream().collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    }

    assertThat(outcomes).isEqualTo(Map.of(201, (long) UNITS, 422, (long) (BUYERS - UNITS)));
    assertThat(fixtures.available(shop, item)).isZero();
    String gateCounter = "t:{" + shop.id() + "}:stock:" + item;
    assertThat(redis.opsForValue().get(gateCounter)).isEqualTo("0");
    assertThat(ShopFixtures.<String>database(db -> db.queryForObject(
        "SELECT available || '/' || reserved FROM inventory WHERE variant_id = ?", String.class, item)))
        .isEqualTo("0/" + UNITS);
    assertThat(ShopFixtures.<Long>database(db -> db.queryForObject(
        "SELECT coalesce(sum(quantity), 0) FROM order_lines WHERE variant_id = ?", Long.class, item)))
        .isEqualTo(UNITS);

    // Units given back reach both the ledger and the gate.
    long order = ShopFixtures.database(db -> db.queryForObject(
        "SELECT min(id) FROM orders WHERE tenant_id = ?", Long.class, shop.id().value()));
    BuyerClient.as(mvc, shop, "SHOP_ADMIN").call(HttpMethod.PATCH, "/api/admin/orders/" + order + "/status",
        "{\"status\":\"CANCELLED\"}").andExpect(MockMvcResultMatchers.status().isOk());
    assertThat(fixtures.available(shop, item)).isEqualTo(1);
    assertThat(redis.opsForValue().get(gateCounter)).isEqualTo("1");
  }
}
