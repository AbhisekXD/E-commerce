package com.shop.common.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.common.event.EventPublisher;
import com.shop.common.event.StockStatusChangedEvent;
import com.shop.common.tenant.TenantContext;
import com.shop.support.AbstractIntegrationTest;
import com.shop.support.TestDatabase;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import java.sql.SQLException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

class OutboxIT extends AbstractIntegrationTest {

  private static final StockStatusChangedEvent EVENT = new StockStatusChangedEvent(1L, 2L, "LOW_STOCK", 3);

  @Autowired EventPublisher publisher;
  @Autowired TransactionTemplate tx;
  @Autowired JdbcTemplate app;
  private TestShop shop;

  @BeforeEach
  void createShop() {
    shop = TestShops.create();
  }

  @Test
  void eventExistsExactlyWhenTheChangeCommits() throws SQLException {
    TenantContext.runAs(shop.id(), () -> {
      tx.executeWithoutResult(s -> {
        publisher.publish(EVENT);
        s.setRollbackOnly();
      });
      tx.executeWithoutResult(s -> publisher.publish(EVENT));
    });

    try (var c = TestDatabase.asPlatform();
        var rs = c.createStatement().executeQuery(
            "SELECT topic, aggregate_id, event_type, payload->>'status' FROM outbox_events WHERE tenant_id = '"
                + shop.id() + "'")) {
      assertThat(rs.next()).isTrue();
      assertThat(new String[] {rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)})
          .containsExactly("shop.inventory.v1", "2", "StockStatusChangedEvent", "LOW_STOCK");
      assertThat(rs.next()).as("the rolled back event").isFalse();
    }
  }

  @Test
  void publishingOutsideATransactionIsRefused() {
    TenantContext.runAs(shop.id(), () ->
        assertThatThrownBy(() -> publisher.publish(EVENT)).isInstanceOf(IllegalTransactionStateException.class));
  }

  @Test
  void requestsCannotReadTheOutbox() {
    TenantContext.runAs(shop.id(), () -> assertThatThrownBy(() -> tx.execute(s ->
        app.queryForList("SELECT * FROM outbox_events"))).hasStackTraceContaining("permission denied"));
  }
}
