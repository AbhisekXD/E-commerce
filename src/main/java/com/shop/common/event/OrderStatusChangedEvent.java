package com.shop.common.event;

import java.math.BigDecimal;

/** Every order transition, including creation. customerSubject is the Keycloak user id. */
public record OrderStatusChangedEvent(Long orderId, Long customerId, String customerSubject, String status, BigDecimal total,
    long version) implements DomainEvent {

  @Override
  public String topic() {
    return "shop.orders.v1";
  }

  @Override
  public String aggregateId() {
    return String.valueOf(orderId);
  }
}
