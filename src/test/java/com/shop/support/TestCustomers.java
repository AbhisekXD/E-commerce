package com.shop.support;

import com.shop.support.TestShops.TestShop;
import java.sql.SQLException;
import java.util.UUID;

public final class TestCustomers {

  private TestCustomers() {}

  /** Stores a customer profile and returns its id. */
  public static long create(TestShop shop, UUID subject) {
    try (var connection = TestDatabase.asPlatform();
        var ps = connection.prepareStatement(
            "INSERT INTO customers (tenant_id, keycloak_id, email) VALUES (?, ?, ?) RETURNING id")) {
      ps.setObject(1, shop.id().value());
      ps.setObject(2, subject);
      ps.setString(3, subject + "@shop.test");
      try (var rs = ps.executeQuery()) {
        rs.next();
        return rs.getLong(1);
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }
}
