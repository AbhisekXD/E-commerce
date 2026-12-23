package com.shop.notification.infrastructure;

import com.shop.common.tenant.TenantContext;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Remembers who placed an order, because payment events name only the order. */
@Component
@RequiredArgsConstructor
public class OrderOwners {

  public record Owner(Long customerId, String customerSubject) {}

  private final JdbcClient jdbc;

  public void remember(Long orderId, Owner owner) {
    jdbc.sql("""
            INSERT INTO notification_order_owners (tenant_id, order_id, customer_id, customer_subject)
            VALUES (?, ?, ?, ?) ON CONFLICT (tenant_id, order_id) DO NOTHING""")
        .params(TenantContext.require().value(), orderId, owner.customerId(), owner.customerSubject()).update();
  }

  public Optional<Owner> find(Long orderId) {
    return jdbc.sql("SELECT customer_id, customer_subject FROM notification_order_owners WHERE tenant_id = ? AND order_id = ?")
        .params(TenantContext.require().value(), orderId).query(Owner.class).optional();
  }
}
