package com.shop.migration;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.support.TestDatabase;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

/** Applies the migrations one at a time on an untouched server and checks the state around each. */
class MigrationStepsIT {

  private static final String[] CATALOG = {
    "categories", "products", "product_options", "product_option_values", "product_variants", "variant_option_values"
  };

  private static final String[] EVENTS = {"outbox_events", "processed_events", "shedlock"};
  private static final String[] NOTIFICATIONS = {"notifications", "notification_order_owners"};

  @Test
  void eachMigrationMovesTheDatabaseFromTheExpectedStateToTheNext() {
    try (PostgreSQLContainer<?> pg = TestDatabase.newContainer()) {
      pg.start();
      var db = new JdbcTemplate(
          new DriverManagerDataSource(pg.getJdbcUrl(), TestDatabase.OWNER, TestDatabase.OWNER_PASSWORD));

      assertThat(tables(db)).isEmpty();
      assertThat(roles(db)).isEmpty();

      assertThat(migrateTo(pg, "1")).isEqualTo(1);
      assertThat(roles(db)).containsExactly("shop_app", "shop_platform");
      assertThat(tables(db)).containsExactlyInAnyOrder("tenants", "tenant_domains");
      db.update("INSERT INTO tenants (slug, name, status) VALUES ('kept', 'Kept', 'ACTIVE')");

      assertThat(migrateTo(pg, "2")).isEqualTo(1);
      assertThat(tables(db)).containsExactlyInAnyOrder("tenants", "tenant_domains", "customers");

      assertThat(migrateTo(pg, "3")).isEqualTo(1);
      assertThat(tables(db)).hasSize(9).contains("customers").contains(CATALOG);
      assertThat(db.queryForObject("SELECT name FROM tenants WHERE slug = 'kept'", String.class)).isEqualTo("Kept");

      assertThat(migrateTo(pg, "4")).isEqualTo(1);
      assertThat(tables(db)).hasSize(12).contains("inventory", "stock_reservations", "stock_adjustments");

      assertThat(migrateTo(pg, "5")).isEqualTo(1);
      assertThat(tables(db)).hasSize(13).contains("media");
      assertThat(db.queryForObject("SELECT name FROM tenants WHERE slug = 'kept'", String.class)).isEqualTo("Kept");

      assertThat(tables(db)).doesNotContain(EVENTS).doesNotContain(NOTIFICATIONS);
      assertThat(migrateTo(pg, "6")).isEqualTo(1);
      assertThat(tables(db)).contains(EVENTS).doesNotContain(NOTIFICATIONS);
      assertThat(migrateTo(pg, "7")).isEqualTo(1);
      assertThat(tables(db)).contains(NOTIFICATIONS);
      assertThat(db.queryForObject("SELECT name FROM tenants WHERE slug = 'kept'", String.class)).isEqualTo("Kept");

      assertThat(migrateTo(pg, "8")).isEqualTo(1);
      assertThat(tables(db)).contains("carts", "cart_items", "wishlist_items").doesNotContain("orders");
      assertThat(migrateTo(pg, "9")).isEqualTo(1);
      assertThat(tables(db)).contains("orders", "order_lines").doesNotContain("payments");
      assertThat(migrateTo(pg, "10")).isEqualTo(1);
      assertThat(tables(db)).hasSize(25).contains("payments", "processed_webhooks");
      assertThat(db.queryForObject("SELECT name FROM tenants WHERE slug = 'kept'", String.class)).isEqualTo("Kept");

      assertThat(migrateTo(pg, "11")).isEqualTo(1);
      assertThat(tables(db)).hasSize(25);
      assertThat(db.queryForList("SELECT indexname FROM pg_indexes WHERE indexdef LIKE '%UNIQUE%(deleted_at IS NULL)' ORDER BY 1",
          String.class)).containsExactly("uk_products_tenant_slug", "uk_variants_tenant_sku");

      assertThat(migrateTo(pg, "latest")).as("running again changes nothing").isZero();
    }
  }

  private static int migrateTo(PostgreSQLContainer<?> pg, String version) {
    return Flyway.configure()
        .dataSource(pg.getJdbcUrl(), TestDatabase.OWNER, TestDatabase.OWNER_PASSWORD)
        .placeholders(Map.of(
            "shop_app_password", TestDatabase.APP_PASSWORD,
            "shop_platform_password", TestDatabase.PLATFORM_PASSWORD))
        .target(version)
        .load()
        .migrate()
        .migrationsExecuted;
  }

  private static List<String> tables(JdbcTemplate db) {
    return db.queryForList(
        "SELECT tablename FROM pg_tables WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history'",
        String.class);
  }

  private static List<String> roles(JdbcTemplate db) {
    return db.queryForList("SELECT rolname FROM pg_roles WHERE rolname LIKE 'shop\\_%' ORDER BY 1", String.class);
  }
}
