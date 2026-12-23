package com.shop.common.event;

/** A notification was stored for a customer. */
public record NotificationCreatedEvent(Long notificationId, Long customerId, String customerSubject, String title, String link) implements DomainEvent {

  @Override
  public String topic() {
    return "shop.notifications.v1";
  }

  @Override
  public String aggregateId() {
    return String.valueOf(customerId);
  }
}
