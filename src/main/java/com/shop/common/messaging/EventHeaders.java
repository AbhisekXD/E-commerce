package com.shop.common.messaging;

/** Kafka record headers. Consumers need them before they can read the body. */
public final class EventHeaders {

  public static final String EVENT_ID = "eventId";
  public static final String EVENT_TYPE = "eventType";
  public static final String TENANT_ID = "tenantId";

  private EventHeaders() {
    throw new AssertionError("utility class");
  }
}
