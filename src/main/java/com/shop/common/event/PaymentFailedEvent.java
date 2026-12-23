package com.shop.common.event;

/** A payment attempt failed or did not match the order. */
public record PaymentFailedEvent(Long orderId, Long paymentId, String reason) implements DomainEvent {

  @Override
  public String topic() {
    return "shop.payments.v1";
  }

  @Override
  public String aggregateId() {
    return String.valueOf(orderId);
  }
}
