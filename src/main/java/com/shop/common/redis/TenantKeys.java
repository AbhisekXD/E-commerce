package com.shop.common.redis;

import com.shop.common.tenant.TenantContext;

/** Every Redis key of a shop starts with its id. The braces keep one shop's keys together in a cluster. */
public final class TenantKeys {

  private TenantKeys() {
    throw new AssertionError("utility class");
  }

  public static String of(String suffix) {
    return "t:{" + TenantContext.require() + "}:" + suffix;
  }
}
