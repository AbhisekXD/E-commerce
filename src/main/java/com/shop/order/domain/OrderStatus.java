package com.shop.order.domain;

import java.util.Set;

/** Each status knows where it may go next. */
public enum OrderStatus {
  PENDING_PAYMENT,
  PAID,
  SHIPPED,
  DELIVERED,
  CANCELLED,
  EXPIRED,
  REFUNDED;

  public Set<OrderStatus> next() {
    return switch (this) {
      case PENDING_PAYMENT -> Set.of(PAID, CANCELLED, EXPIRED);
      case PAID -> Set.of(SHIPPED, CANCELLED, REFUNDED);
      case SHIPPED -> Set.of(DELIVERED);
      case DELIVERED -> Set.of(REFUNDED);
      case CANCELLED, EXPIRED, REFUNDED -> Set.of();
    };
  }

  public boolean canMoveTo(OrderStatus target) {
    return next().contains(target);
  }
}
