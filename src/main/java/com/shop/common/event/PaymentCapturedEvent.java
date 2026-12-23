package com.shop.common.event;

/** Money was received and matched the order. */
public record PaymentCapturedEvent(Long orderId, Long paymentId, long amountMinor, String currency) implements DomainEvent {

  @Override
  public String topic() {
    return "shop.payments.v1";
  }

  @Override
  public String aggregateId() {
    return String.valueOf(orderId);
  }
}
