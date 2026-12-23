package com.shop.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import org.testcontainers.containers.PostgreSQLContainer;

/** One PostgreSQL container per JVM, with a random password for each role. Removed by Ryuk at exit. */
public final class TestDatabase {

  public static final String IMAGE = "postgres:16-alpine";
  public static final String OWNER = "shop";
  public static final String OWNER_PASSWORD = UUID.randomUUID().toString();
  public static final String APP_PASSWORD = UUID.randomUUID().toString();
  public static final String PLATFORM_PASSWORD = UUID.randomUUID().toString();

  private static final PostgreSQLContainer<?> CONTAINER = newContainer();

  static {
    CONTAINER.start();
  }

  private TestDatabase() {}

  /** A separate, not yet started container, for tests that need an untouched server. */
  public static PostgreSQLContainer<?> newContainer() {
    return new PostgreSQLContainer<>(IMAGE)
        .withDatabaseName("shop")
        .withUsername(OWNER)
        .withPassword(OWNER_PASSWORD)
        // Spring keeps several application contexts open at once, each with a full connection pool.
        .withCommand("postgres", "-c", "fsync=off", "-c", "max_connections=300");
  }

  public static String jdbcUrl() {
    return CONTAINER.getJdbcUrl();
  }

  /** Connects as the request role, which is subject to RLS. */
  public static Connection asApp() throws SQLException {
    return DriverManager.getConnection(jdbcUrl(), "shop_app", APP_PASSWORD);
  }

  /** Connects as the platform role, which sees every tenant. */
  public static Connection asPlatform() throws SQLException {
    return DriverManager.getConnection(jdbcUrl(), "shop_platform", PLATFORM_PASSWORD);
  }
}
