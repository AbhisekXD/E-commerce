package com.shop.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.catalog.application.ProductAdminService;
import com.shop.common.tenant.TenantContext;
import com.shop.inventory.application.StockGateLoader;
import com.shop.inventory.application.StockGateReconciler;
import com.shop.inventory.application.port.StockGate;
import com.shop.inventory.application.port.StockGate.Result;
import com.shop.support.AbstractIntegrationTest;
import com.shop.support.TestProducts;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class StockGateIT extends AbstractIntegrationTest {

  @Autowired StockGate gate;
  @Autowired StockGateLoader loader;
  @Autowired StockGateReconciler reconciler;
  @Autowired StringRedisTemplate redis;
  @Autowired ProductAdminService products;

  private final TestShop shop = TestShops.create();

  private Result acquire(TestShop where, String order, Map<Long, Integer> lines) {
    return TenantContext.<Result, RuntimeException>callAs(where.id(), () -> gate.tryAcquire(order, lines));
  }

  private String counter(TestShop where, long variantId) {
    return redis.opsForValue().get("t:{" + where.id() + "}:stock:" + variantId);
  }

  private void load(TestShop where, Map<Long, Integer> stock) {
    TenantContext.runAs(where.id(), () -> loader.load(stock));
  }

  @Test
  void takesAllLinesOrNone() {
    load(shop, Map.of(1L, 5, 2L, 1));
    assertThat(acquire(shop, "a", Map.of(1L, 2, 2L, 2))).isEqualTo(Result.SOLD_OUT);
    assertThat(counter(shop, 1)).isEqualTo("5");
    assertThat(acquire(shop, "a", Map.of(1L, 2, 2L, 1))).isEqualTo(Result.ACQUIRED);
    assertThat(acquire(shop, "a", Map.of(1L, 2, 2L, 1))).as("same order again").isEqualTo(Result.ACQUIRED);
    assertThat(List.of(counter(shop, 1), counter(shop, 2))).containsExactly("3", "0");
  }

  @Test
  void releaseGivesBackOnce() {
    load(shop, Map.of(1L, 5));
    acquire(shop, "a", Map.of(1L, 2));
    TenantContext.runAs(shop.id(), () -> {
      gate.release("a");
      gate.release("a");
      gate.release("never seen");
    });
    assertThat(counter(shop, 1)).isEqualTo("5");
  }

  @Test
  void releaseDoesNotInventAMissingCounter() {
    load(shop, Map.of(1L, 5));
    acquire(shop, "a", Map.of(1L, 2));
    redis.delete("t:{" + shop.id() + "}:stock:1");
    TenantContext.runAs(shop.id(), () -> gate.release("a"));
    assertThat(counter(shop, 1)).isNull();
  }

  @Test
  void stockThatIsNotLoadedLeavesTheDecisionToTheDatabase() {
    assertThat(acquire(shop, "a", Map.of(99L, 1))).isEqualTo(Result.UNAVAILABLE);
  }

  @Test
  void shopsHaveTheirOwnCounters() {
    var other = TestShops.create();
    load(shop, Map.of(1L, 1));
    load(other, Map.of(1L, 1));
    assertThat(acquire(shop, "a", Map.of(1L, 1))).isEqualTo(Result.ACQUIRED);
    assertThat(acquire(other, "a", Map.of(1L, 1))).isEqualTo(Result.ACQUIRED);
    assertThat(acquire(shop, "b", Map.of(1L, 1))).isEqualTo(Result.SOLD_OUT);
  }

  @Test
  void neverHandsOutMoreThanThereIs() throws Exception {
    load(shop, Map.of(1L, 50));
    try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
      var results = IntStream.range(0, 200)
          .mapToObj(i -> exec.submit(() -> acquire(shop, "order-" + i, Map.of(1L, 1)))).toList();
      int acquired = 0;
      for (var r : results) {
        acquired += r.get() == Result.ACQUIRED ? 1 : 0;
      }
      assertThat(acquired).isEqualTo(50);
    }
    assertThat(counter(shop, 1)).isEqualTo("0");
  }

  @Test
  void newProductsAreLoadedAndDriftIsCorrected() {
    long variant = TestProducts.withStock(products, shop, "gate", 8).variants().getFirst().id();
    assertThat(counter(shop, variant)).isEqualTo("8");
    load(shop, Map.of(variant, 3));
    reconciler.reconcile();
    assertThat(counter(shop, variant)).isEqualTo("8");
  }
}
