package com.shop.common.event;

/** Records an event in the current transaction; it is delivered only if that transaction commits. */
public interface EventPublisher {

  /** Must be called inside a transaction. */
  void publish(DomainEvent event);
}
