package com.shop.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.support.TestDatabase;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

/** State before and after V8 to V10, with existing rows, and the rules those tables enforce themselves. */
class OrderMigrationsIT {

  @Test
  void cartOrdersAndPaymentsAreAddedToAnExistingDatabase() {
    try (PostgreSQLContainer<?> pg = TestDatabase.newContainer()) {
      pg.start();
      var db = new JdbcTemplate(
          new DriverManagerDataSource(pg.getJdbcUrl(), TestDatabase.OWNER, TestDatabase.OWNER_PASSWORD));
      migrateTo(pg, "5");
      assertThat(tables(db)).contains("customers", "product_variants").doesNotContain("carts", "orders", "payments");
      UUID shop = newShop(db, "a");
      UUID otherShop = newShop(db, "b");
      long customer = newCustomer(db, shop);
      long stranger = newCustomer(db, otherShop);

      migrateTo(pg, "8");
      assertThat(tables(db)).contains("carts", "cart_items", "wishlist_items").doesNotContain("orders");
      migrateTo(pg, "9");
      assertThat(tables(db)).contains("orders", "order_lines").doesNotContain("payments");
      migrateTo(pg, "10");
      assertThat(tables(db)).contains("payments", "processed_webhooks");
      assertThat(db.queryForObject("SELECT count(*) FROM customers", Long.class)).as("old rows are kept").isEqualTo(2);

      long order = newOrder(db, shop, customer, "key");
      newOrder(db, otherShop, stranger, "key");
      rejected("fk_reservations_order", () -> holdStock(db, shop, order + 1_000));
      rejected("uk_orders_customer_idem", () -> newOrder(db, shop, customer, "key"));
      rejected("fk_orders_customer", () -> newOrder(db, shop, stranger, "other"));
      newPayment(db, shop, order, "PENDING");
      rejected("uk_payments_open_attempt", () -> newPayment(db, shop, order, "PENDING"));
      newPayment(db, shop, order, "FAILED");
      rejected("fk_payments_order", () -> newPayment(db, otherShop, order, "FAILED"));
      rejected("ck_payments_status", () -> newPayment(db, shop, order, "LOST"));
    }
  }

  private static void rejected(String constraint, org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
    assertThatThrownBy(action).isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining(constraint);
  }

  private static UUID newShop(JdbcTemplate db, String slug) {
    return db.queryForObject("INSERT INTO tenants (slug, name, status) VALUES (?, 'Shop', 'ACTIVE') RETURNING id", UUID.class, slug);
  }

  private static long newCustomer(JdbcTemplate db, UUID shop) {
    return db.queryForObject("INSERT INTO customers (tenant_id, keycloak_id, email) VALUES (?, ?, 'a@shop.test') RETURNING id",
        Long.class, shop, UUID.randomUUID());
  }

  private static long newOrder(JdbcTemplate db, UUID shop, long customer, String key) {
    return db.queryForObject("""
        INSERT INTO orders (tenant_id, customer_id, customer_subject, customer_email, idempotency_key, status, total,
          currency, ship_full_name, ship_phone, ship_line1, ship_city, ship_state, ship_pincode)
        VALUES (?, ?, gen_random_uuid(), 'a@shop.test', ?, 'PENDING_PAYMENT', 10, 'INR', 'A', '9876543210', 'L', 'C',
          'S', '560001') RETURNING id""", Long.class, shop, customer, key);
  }

  private static void holdStock(JdbcTemplate db, UUID shop, long order) {
    long product = db.queryForObject("INSERT INTO products (tenant_id, slug, name) VALUES (?, 'p', 'P') RETURNING id",
        Long.class, shop);
    long variant = db.queryForObject(
        "INSERT INTO product_variants (tenant_id, product_id, sku, price, combo_key) VALUES (?, ?, 's', 10, '') RETURNING id",
        Long.class, shop, product);
    db.update("INSERT INTO stock_reservations (tenant_id, order_id, variant_id, quantity, status, expires_at) "
        + "VALUES (?, ?, ?, 1, 'HELD', now())", shop, order, variant);
  }

  private static void newPayment(JdbcTemplate db, UUID shop, long order, String status) {
    db.update("INSERT INTO payments (tenant_id, order_id, method, expected_minor, currency, status) VALUES (?, ?, 'RAZORPAY', 1000, 'INR', ?)",
        shop, order, status);
  }

  private static void migrateTo(PostgreSQLContainer<?> pg, String version) {
    Flyway.configure().dataSource(pg.getJdbcUrl(), TestDatabase.OWNER, TestDatabase.OWNER_PASSWORD)
        .placeholders(Map.of("shop_app_password", TestDatabase.APP_PASSWORD,
            "shop_platform_password", TestDatabase.PLATFORM_PASSWORD))
        .target(version).load().migrate();
  }

  private static List<String> tables(JdbcTemplate db) {
    return db.queryForList("SELECT tablename FROM pg_tables WHERE schemaname = 'public'", String.class);
  }
}
