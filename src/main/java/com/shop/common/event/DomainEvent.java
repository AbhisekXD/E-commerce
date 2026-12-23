package com.shop.common.event;

/** Something that happened to one aggregate. Sent as JSON, so implementations are plain records. */
public interface DomainEvent {

  /** Kafka topic, e.g. {@code shop.orders.v1}. */
  String topic();

  /** Events with the same id keep their order. */
  String aggregateId();
}
