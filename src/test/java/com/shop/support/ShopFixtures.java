package com.shop.support;

import com.shop.common.tenant.TenantContext;
import com.shop.inventory.application.port.StockAdminPort;
import com.shop.inventory.application.port.StockQueryPort;
import com.shop.support.TestShops.TestShop;
import java.math.BigDecimal;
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

  private final StockAdminPort stockAdmin;
  private final StockQueryPort stock;
  private final TransactionTemplate tx;

  ShopFixtures(StockAdminPort stockAdmin, StockQueryPort stock, PlatformTransactionManager transactions) {
    this.stockAdmin = stockAdmin;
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

  /** Returns the variant id. */
  public long variant(TestShop shop, String price, int units) {
    UUID tenant = shop.id().value();
    String unique = UUID.randomUUID().toString();
    long[] ids = database(db -> {
      long product = db.queryForObject("INSERT INTO products (tenant_id, slug, name) VALUES (?, ?, 'Cotton T-shirt') RETURNING id",
          Long.class, tenant, unique);
      long variant = db.queryForObject("""
          INSERT INTO product_variants (tenant_id, product_id, sku, price, combo_key) VALUES (?, ?, ?, ?, '')
          RETURNING id""", Long.class, tenant, product, unique, new BigDecimal(price));
      return new long[] {product, variant};
    });
    TenantContext.runAs(shop.id(), () -> tx.executeWithoutResult(s -> stockAdmin.create(ids[0], ids[1], units)));
    return ids[1];
  }

  public int available(TestShop shop, long variantId) {
    return TenantContext.<Integer, RuntimeException>callAs(shop.id(),
        () -> tx.execute(s -> stock.availableFor(List.of(variantId)).get(variantId)));
  }
}
