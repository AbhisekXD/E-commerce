package com.shop.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.catalog.application.ProductAdminService;
import com.shop.common.tenant.TenantContext;
import com.shop.inventory.application.ReservationExpiryJob;
import com.shop.inventory.application.port.StockReservationPort;
import com.shop.inventory.domain.InsufficientStockException;
import com.shop.inventory.domain.Inventory;
import com.shop.inventory.infrastructure.InventoryRepository;
import com.shop.support.AbstractIntegrationTest;
import com.shop.support.ShopFixtures;
import com.shop.support.TestDatabase;
import com.shop.support.TestProducts;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.CannotCreateTransactionException;

class InventoryIT extends AbstractIntegrationTest {

  @Autowired MockMvc mvc;
  @Autowired ProductAdminService products;
  @Autowired StockReservationPort stock;
  @Autowired InventoryRepository inventory;
  @Autowired ReservationExpiryJob expiry;

  private TestShop shop;
  private long small;
  private long large;
  private List<Long> orders;

  @BeforeEach
  void twoVariants() {
    shop = TestShops.create();
    var variants = TestProducts.withStock(products, shop, "shirt", 50, 300).variants();
    small = variants.get(0).id();
    large = variants.get(1).id();
    orders = ShopFixtures.orders(shop, 200);
  }

  private void assertStock(long variantId, int available, int reserved) {
    var row = TenantContext.<Inventory, RuntimeException>callAs(shop.id(),
        () -> inventory.findByVariantId(variantId).orElseThrow());
    assertThat(List.of(row.getAvailable(), row.getReserved())).containsExactly(available, reserved);
  }

  /** 200 orders for 50 units, listing the variants in opposite orders to provoke a deadlock. */
  @Test
  void neverOversellsUnderContention() throws Exception {
    try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
      var start = new CountDownLatch(1);
      List<Future<Boolean>> results = LongStream.rangeClosed(1, 200).mapToObj(order -> exec.submit(() -> {
        start.await();
        return TenantContext.<Boolean, RuntimeException>callAs(shop.id(), () -> tryReserve(order));
      })).toList();
      start.countDown();
      int succeeded = 0;
      for (var result : results) {
        succeeded += result.get(60, TimeUnit.SECONDS) ? 1 : 0;
      }
      assertThat(succeeded).isEqualTo(50);
    }
    assertStock(small, 0, 50);
    assertStock(large, 250, 50);
  }

  private boolean tryReserve(long order) {
    var lines = new LinkedHashMap<Long, Integer>();
    lines.put(order % 2 == 0 ? small : large, 1);
    lines.put(order % 2 == 0 ? large : small, 1);
    while (true) {
      try {
        stock.reserve(orders.get((int) order - 1), lines);
        return true;
      } catch (InsufficientStockException e) {
        return false;
      } catch (CannotCreateTransactionException e) {
        Thread.onSpinWait(); // the pool is smaller than the crowd; a shopper would retry too
      }
    }
  }

  @Test
  void releaseAndCommitCountOnce() {
    TenantContext.runAs(shop.id(), () -> {
      stock.reserve(orders.get(0), Map.of(small, 2, large, 3));
      stock.reserve(orders.get(1), Map.of(small, 4));
      stock.release(orders.get(0));
      stock.release(orders.get(0));
      stock.commit(orders.get(0));
      stock.commit(orders.get(1));
      stock.commit(orders.get(1));
      stock.release(orders.get(1));
    });
    assertStock(small, 46, 0);
    assertStock(large, 300, 0);
  }

  @Test
  void parallelReleasesGiveBackOnce() throws Exception {
    TenantContext.runAs(shop.id(), () -> stock.reserve(orders.get(0), Map.of(small, 5)));
    try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
      var calls = LongStream.range(0, 8)
          .mapToObj(i -> exec.submit(() -> TenantContext.runAs(shop.id(), () -> stock.release(orders.get(0))))).toList();
      for (var call : calls) {
        call.get();
      }
    }
    assertStock(small, 50, 0);
  }

  @Test
  void failedOrderHoldsNothing() {
    assertThatThrownBy(() -> TenantContext.runAs(shop.id(), () -> stock.reserve(orders.get(0), Map.of(small, 51, large, 1))))
        .isInstanceOf(InsufficientStockException.class);
    assertStock(small, 50, 0);
    assertStock(large, 300, 0);
  }

  @Test
  void anotherShopCannotReserveThisStock() {
    var other = TestShops.create();
    assertThatThrownBy(() -> TenantContext.runAs(other.id(), () -> stock.reserve(orders.get(0), Map.of(small, 1))))
        .hasMessageContaining("not found");
    assertStock(small, 50, 0);
  }

  @Test
  void abandonedReservationsComeBack() throws Exception {
    TenantContext.runAs(shop.id(), () -> {
      stock.reserve(orders.get(0), Map.of(small, 2));
      stock.reserve(orders.get(1), Map.of(small, 3));
    });
    try (var db = TestDatabase.asPlatform();
        var ps = db.prepareStatement(
            "UPDATE stock_reservations SET expires_at = now() - interval '1 minute' WHERE tenant_id = ? AND order_id = ?")) {
      ps.setObject(1, shop.id().value());
      ps.setLong(2, orders.getFirst());
      ps.executeUpdate();
    }
    expiry.releaseExpired();
    assertStock(small, 47, 3);
  }

  @Test
  void staffSeeAndCountStock() throws Exception {
    var staff = TestShops.user(shop, UUID.randomUUID(), "SHOP_STAFF");
    mvc.perform(post("/api/admin/inventory/" + small + "/adjust").with(shop.here()).with(staff)
            .contentType("application/json").content("{\"delta\": -46, \"reason\": \"Stock count\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.available").value(4)).andExpect(jsonPath("$.data.status").value("LOW_STOCK"));
    mvc.perform(get("/api/admin/inventory?lowStock=true").with(shop.here()).with(staff))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.totalItems").value(1))
        .andExpect(jsonPath("$.data.items[0].sku").value("shirt-0"))
        .andExpect(jsonPath("$.data.items[0].productName").value("Product shirt"))
        .andExpect(jsonPath("$.data.items[0].label").value("S0"));
    mvc.perform(get("/api/admin/inventory").with(shop.here()).with(staff))
        .andExpect(jsonPath("$.data.totalItems").value(2));

    try (var db = TestDatabase.asPlatform();
        var ps = db.prepareStatement("SELECT delta, available_after, reason FROM stock_adjustments WHERE tenant_id = ?")) {
      ps.setObject(1, shop.id().value());
      try (var rs = ps.executeQuery()) {
        assertThat(rs.next()).isTrue();
        assertThat(List.of(rs.getInt(1), rs.getInt(2), rs.getString(3))).containsExactly(-46, 4, "Stock count");
      }
    }
  }

  @Test
  void invalidOrForbiddenAdjustmentsAreRefused() throws Exception {
    var url = "/api/admin/inventory/" + small + "/adjust";
    var staff = TestShops.user(shop, UUID.randomUUID(), "SHOP_STAFF");
    mvc.perform(post(url).with(shop.here()).with(staff).contentType("application/json")
            .content("{\"delta\": -51, \"reason\": \"typo\"}"))
        .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.message").value("Only 50 in stock"));
    mvc.perform(post(url).with(shop.here()).with(staff).contentType("application/json").content("{\"delta\": 1}"))
        .andExpect(status().isBadRequest());
    mvc.perform(post(url).with(shop.here()).with(TestShops.user(shop, UUID.randomUUID(), "CUSTOMER"))
            .contentType("application/json").content("{\"delta\": 1, \"reason\": \"x\"}"))
        .andExpect(status().isForbidden());
  }
}
