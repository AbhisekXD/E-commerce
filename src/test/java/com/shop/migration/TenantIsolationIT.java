package com.shop.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.support.AbstractIntegrationTest;
import com.shop.support.ShopFixtures;
import com.shop.support.TestDatabase;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/** Proves the database alone keeps shops apart, whatever the application code does. */
class TenantIsolationIT extends AbstractIntegrationTest {

  private static final String CHECK_VIOLATION = "23514";
  private static final String UNIQUE_VIOLATION = "23505";
  private static final String FK_VIOLATION = "23503";
  private static final String RLS_VIOLATION = "42501";

  @Autowired JdbcTemplate appDataSource;

  private Connection appConnection;
  private Connection platformConnection;
  private JdbcTemplate app;
  private JdbcTemplate platform;
  private UUID shopA;
  private UUID shopB;

  @BeforeEach
  void twoShops() throws SQLException {
    appConnection = TestDatabase.asApp();
    platformConnection = TestDatabase.asPlatform();
    app = new JdbcTemplate(new SingleConnectionDataSource(appConnection, true));
    platform = new JdbcTemplate(new SingleConnectionDataSource(platformConnection, true));
    shopA = newTenant();
    shopB = newTenant();
  }

  @AfterEach
  void close() throws SQLException {
    appConnection.close();
    platformConnection.close();
  }

  @Test
  void applicationConnectsAsTheRestrictedRole() {
    assertThat(appDataSource.queryForObject("SELECT current_user", String.class)).isEqualTo("shop_app");
    assertThat(appDataSource.queryForObject(
        "SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname = current_user", Boolean.class)).isFalse();
  }

  @Test
  void everyTableWithATenantIdForcesRowLevelSecurity() {
    // Read from the catalog so a table added by a later migration cannot be forgotten.
    List<String> unprotected = platform.queryForList("""
        SELECT c.relname FROM pg_class c
        JOIN pg_namespace n ON n.oid = c.relnamespace AND n.nspname = 'public'
        JOIN pg_attribute a ON a.attrelid = c.oid AND a.attname = 'tenant_id' AND NOT a.attisdropped
        WHERE c.relkind IN ('r', 'p') AND c.relname <> 'tenant_domains'
          AND NOT (c.relrowsecurity AND c.relforcerowsecurity
                   AND EXISTS (SELECT 1 FROM pg_policy p
                               WHERE p.polrelid = c.oid AND p.polname = 'tenant_isolation'
                                 AND p.polqual IS NOT NULL AND p.polwithcheck IS NOT NULL))""", String.class);
    assertThat(unprotected).isEmpty();
  }

  @Test
  void shopsWithTheSameSlugAndSkuSeeOnlyTheirOwn() {
    long productA = newProduct(shopA, "t-shirt");
    newVariant(shopA, productA, "TS-1", "499", "699", "1");
    long productB = newProduct(shopB, "t-shirt");
    newVariant(shopB, productB, "TS-1", "549", "699", "1");

    actAs(shopA);
    assertThat(app.queryForList("SELECT id FROM products", Long.class)).containsExactly(productA);
    assertThat(app.queryForList("SELECT product_id FROM product_variants", Long.class)).containsExactly(productA);
    actAs(shopB);
    assertThat(app.queryForList("SELECT id FROM products", Long.class)).containsExactly(productB);

    assertThat(platform.queryForList(
        "SELECT id FROM products WHERE tenant_id IN (?, ?)", Long.class, shopA, shopB))
        .containsExactlyInAnyOrder(productA, productB);
  }

  @Test
  void queryWithoutATenantFails() throws SQLException {
    newProduct(shopA, "t-shirt");
    try (Connection fresh = TestDatabase.asApp()) {
      var noTenant = new JdbcTemplate(new SingleConnectionDataSource(fresh, true));
      assertThatThrownBy(() -> noTenant.queryForList("SELECT id FROM products"))
          .hasStackTraceContaining("app.tenant_id");

      // A pooled connection that served an earlier transaction-local tenant must fail too.
      fresh.setAutoCommit(false);
      noTenant.queryForObject("SELECT set_config('app.tenant_id', ?, true)", String.class, shopA.toString());
      assertThat(noTenant.queryForList("SELECT id FROM products")).hasSize(1);
      fresh.commit();
      assertThatThrownBy(() -> noTenant.queryForList("SELECT id FROM products"))
          .hasStackTraceContaining("invalid input syntax for type uuid");
    }
  }

  @Test
  void anotherShopsRowsCannotBeWrittenOrChanged() {
    long productB = newProduct(shopB, "t-shirt");
    actAs(shopA);

    assertRejected(RLS_VIOLATION, () -> app.update(
        "INSERT INTO products (tenant_id, slug, name) VALUES (?, 'x', 'X')", shopB));
    assertThat(app.update("UPDATE products SET name = 'hacked' WHERE id = ?", productB)).isZero();
    assertThat(app.update("DELETE FROM products WHERE id = ?", productB)).isZero();
  }

  @Test
  void foreignKeysCannotReachAnotherShop() {
    long productB = newProduct(shopB, "t-shirt");
    assertRejected(FK_VIOLATION, () -> newVariant(shopA, productB, "TS-1", "499", null, "1"));

    actAs(shopB);
    long categoryB = app.queryForObject(
        "INSERT INTO categories (tenant_id, name) VALUES (?, 'Shirts') RETURNING id", Long.class, shopB);
    actAs(shopA);
    assertRejected(FK_VIOLATION, () -> app.update(
        "INSERT INTO products (tenant_id, slug, name, category_id) VALUES (?, 'x', 'X', ?)", shopA, categoryB));
  }

  @Test
  void joinTableRowsTakeTheCurrentTenant() {
    long product = newProduct(shopA, "t-shirt");
    long variant = newVariant(shopA, product, "TS-1", "499", null, "1");
    long option = app.queryForObject(
        "INSERT INTO product_options (tenant_id, product_id, name, position) VALUES (?, ?, 'Size', 0) RETURNING id",
        Long.class, shopA, product);
    long value = app.queryForObject(
        "INSERT INTO product_option_values (tenant_id, option_id, value, position) VALUES (?, ?, 'L', 0) RETURNING id",
        Long.class, shopA, option);

    app.update("INSERT INTO variant_option_values (variant_id, option_value_id) VALUES (?, ?)", variant, value);

    assertThat(app.queryForObject("SELECT tenant_id FROM variant_option_values", UUID.class)).isEqualTo(shopA);
  }

  @ParameterizedTest
  @CsvSource({"0, , price must be positive", "-1, , price must be positive", "500, 499, mrp below price"})
  void invalidPricesAreRejected(String price, String mrp, String reason) {
    long product = newProduct(shopA, "t-shirt");
    assertRejected(CHECK_VIOLATION, () -> newVariant(shopA, product, "TS-1", price, mrp, "1"));
  }

  @Test
  void duplicatesWithinAShopAreRejected() {
    long product = newProduct(shopA, "t-shirt");
    newVariant(shopA, product, "TS-1", "499", null, "12-31");

    assertRejected(UNIQUE_VIOLATION, () -> newVariant(shopA, product, "TS-2", "499", null, "12-31"));
    assertRejected(UNIQUE_VIOLATION, () -> newVariant(shopA, product, "TS-1", "499", null, "12-32"));
    assertRejected(UNIQUE_VIOLATION, () -> newProduct(shopA, "t-shirt"));
  }

  @Test
  void requestRoleCanReadButNotChangeTenants() {
    assertThat(app.queryForList("SELECT slug FROM tenants WHERE id = ?", shopA)).hasSize(1);
    assertRejected(RLS_VIOLATION, () -> app.update("UPDATE tenants SET status = 'SUSPENDED' WHERE id = ?", shopA));
  }

  @Test
  void stockAndImagesStayInTheirShop() {
    long productA = newProduct(shopA, "t-shirt");
    long variantA = newVariant(shopA, productA, "TS-1", "499", null, "1");
    long secondVariantA = newVariant(shopA, productA, "TS-2", "499", null, "2");
    long otherProductA = newProduct(shopA, "mug");
    long productB = newProduct(shopB, "t-shirt");
    long variantB = newVariant(shopB, productB, "TS-1", "499", null, "1");
    long orderA = ShopFixtures.orders(shopA, 1).getFirst();
    long orderB = ShopFixtures.orders(shopB, 1).getFirst();
    String stock = "INSERT INTO inventory (tenant_id, product_id, variant_id, available) VALUES (?, ?, ?, ?)";
    String hold = "INSERT INTO stock_reservations (tenant_id, order_id, variant_id, quantity, status, expires_at) "
        + "VALUES (?, ?, ?, 1, 'HELD', now())";
    String image = "INSERT INTO media (tenant_id, product_id, object_key, content_type, size_bytes) "
        + "VALUES (?, ?, 'tenants/' || ?::text || '/a.jpg', 'image/jpeg', 1)";

    actAs(shopA);
    app.update(stock, shopA, productA, variantA, 5);
    app.update(hold, shopA, orderA, variantA);
    app.update(image, shopA, productA, shopA);
    assertRejected(FK_VIOLATION, () -> app.update(hold, shopA, orderA, variantB));
    assertRejected(FK_VIOLATION, () -> app.update(hold, shopA, orderB, secondVariantA));
    assertRejected(FK_VIOLATION, () -> app.update(image, shopA, productB, shopA + "/b"));
    assertRejected(CHECK_VIOLATION, () -> app.update(image, shopA, productA, shopB));
    assertRejected(FK_VIOLATION, () -> app.update(stock, shopA, otherProductA, secondVariantA, 5));
    assertRejected(CHECK_VIOLATION, () -> app.update("UPDATE inventory SET available = -1"));
    assertRejected(UNIQUE_VIOLATION, () -> app.update(hold, shopA, orderA, variantA));

    actAs(shopB);
    for (String table : List.of("inventory", "stock_reservations", "media")) {
      assertThat(app.queryForObject("SELECT count(*) FROM " + table, Integer.class)).as(table).isZero();
    }
    assertThat(app.queryForList("SELECT id FROM orders", Long.class)).containsExactly(orderB);
    assertThat(app.update("UPDATE inventory SET available = 0")).isZero();
    assertRejected(RLS_VIOLATION, () -> app.update(hold, shopA, orderA, variantA));
  }

  @Test
  void stockAuditTrailCannotBeRewritten() {
    actAs(shopA);
    assertRejected(RLS_VIOLATION, () -> app.update("UPDATE stock_adjustments SET delta = 1"));
    assertRejected(RLS_VIOLATION, () -> app.update("DELETE FROM stock_adjustments"));
  }

  private static void assertRejected(String sqlState, org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
    assertThatThrownBy(action).rootCause()
        .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo(sqlState));
  }

  private void actAs(UUID tenant) {
    app.queryForObject("SELECT set_config('app.tenant_id', ?, false)", String.class, tenant.toString());
  }

  private UUID newTenant() {
    return platform.queryForObject(
        "INSERT INTO tenants (slug, name, status) VALUES (?, 'Test shop', 'ACTIVE') RETURNING id",
        UUID.class, UUID.randomUUID().toString());
  }

  private long newProduct(UUID tenant, String slug) {
    actAs(tenant);
    return app.queryForObject(
        "INSERT INTO products (tenant_id, slug, name) VALUES (?, ?, 'T-shirt') RETURNING id", Long.class, tenant, slug);
  }

  private long newVariant(UUID tenant, long product, String sku, String price, String mrp, String combo) {
    actAs(tenant);
    return app.queryForObject("""
        INSERT INTO product_variants (tenant_id, product_id, sku, price, mrp, combo_key)
        VALUES (?, ?, ?, ?::numeric, ?::numeric, ?) RETURNING id""",
        Long.class, tenant, product, sku, price, mrp, combo);
  }
}
