package com.shop.support;

import com.shop.catalog.application.ProductAdminService;
import com.shop.common.tenant.TenantContext;
import com.shop.inventory.application.port.StockQueryPort;
import com.shop.support.TestShops.TestShop;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Sellable items with stock, and a look at the database across tenants. */
@Component
public class ShopFixtures {

  private final ProductAdminService products;
  private final StockQueryPort stock;
  private final TransactionTemplate tx;

  ShopFixtures(ProductAdminService products, StockQueryPort stock, PlatformTransactionManager transactions) {
    this.products = products;
    this.stock = stock;
    this.tx = new TransactionTemplate(transactions);
  }

  @FunctionalInterface
  public interface DatabaseWork<T> {
    T run(JdbcTemplate db);
  }

  /** Runs as the platform role, which sees every shop. */
  public static <T> T database(DatabaseWork<T> work) {
    try (var connection = TestDatabase.asPlatform()) {
      return work.run(new JdbcTemplate(new SingleConnectionDataSource(connection, true)));
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  public long variant(TestShop shop, String price, int units) {
    return TestProducts.item(products, shop, price, units);
  }

  /** Bare order rows of one customer, for tests of modules that only refer to orders. */
  public static List<Long> orders(TestShop shop, int count) {
    return orders(shop.id().value(), count);
  }

  public static List<Long> orders(UUID tenant, int count) {
    return database(db -> {
      long customer = db.queryForObject(
          "INSERT INTO customers (tenant_id, keycloak_id, email) VALUES (?, gen_random_uuid(), 'a@shop.test') RETURNING id",
          Long.class, tenant);
      return db.queryForList("""
          INSERT INTO orders (tenant_id, customer_id, customer_subject, customer_email, idempotency_key, status, total,
            currency, ship_full_name, ship_phone, ship_line1, ship_city, ship_state, ship_pincode)
          SELECT ?, ?, gen_random_uuid(), 'a@shop.test', 'k' || n, 'PENDING_PAYMENT', 10, 'INR', 'A', '9876543210', 'L',
            'C', 'S', '560001' FROM generate_series(1, ?) n RETURNING id""", Long.class, tenant, customer, count);
    });
  }

  public int available(TestShop shop, long variantId) {
    return TenantContext.<Integer, RuntimeException>callAs(shop.id(),
        () -> tx.execute(s -> stock.availableFor(List.of(variantId)).get(variantId)));
  }
}
