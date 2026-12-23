package com.shop.common.event;

/** One attempt was declined, or (AMOUNT_MISMATCH) the money did not match. The order itself is still open. */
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
