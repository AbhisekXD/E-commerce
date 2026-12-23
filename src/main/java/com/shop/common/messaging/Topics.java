package com.shop.common.messaging;

import java.time.Duration;
import java.util.List;

/** Every topic the platform uses. A breaking change of an event creates a v2 topic. */
public final class Topics {

  public static final String CATALOG = "shop.catalog.v1";
  public static final String INVENTORY = "shop.inventory.v1";
  public static final String ORDERS = "shop.orders.v1";
  public static final String PAYMENTS = "shop.payments.v1";
  public static final String NOTIFICATIONS = "shop.notifications.v1";
  public static final String MEDIA = "shop.media.v1";

  /** Where an event goes after a consumer gave up on it. */
  public static final String DLT_SUFFIX = ".DLT";

  public record Spec(String name, int partitions, Duration retention) {}

  public static final List<Spec> ALL = List.of(
      new Spec(CATALOG, 6, Duration.ofDays(7)),
      new Spec(INVENTORY, 12, Duration.ofDays(3)),
      new Spec(ORDERS, 12, Duration.ofDays(30)),
      new Spec(PAYMENTS, 6, Duration.ofDays(30)),
      new Spec(NOTIFICATIONS, 6, Duration.ofDays(7)),
      new Spec(MEDIA, 3, Duration.ofDays(7)));

  public static final Duration DLT_RETENTION = Duration.ofDays(30);

  private Topics() {
    throw new AssertionError("utility class");
  }
}
