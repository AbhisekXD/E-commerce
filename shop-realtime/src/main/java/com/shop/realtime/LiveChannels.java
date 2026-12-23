package com.shop.realtime;

import java.util.UUID;

/** Redis channel names, shared with the publisher in the main application. */
final class LiveChannels {

  private LiveChannels() {}

  static String product(UUID tenantId, long productId) {
    return "live:t:" + tenantId + ":product:" + productId;
  }

  static String user(UUID tenantId, String subject) {
    return "live:t:" + tenantId + ":user:" + subject;
  }
}
