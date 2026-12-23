package com.shop.common.cache;

/** Entries that events evict. Reader and evictor must agree on name and key. */
public final class CacheNames {

  /** Product page without stock, keyed by slug. Evicted by ProductChangedEvent. */
  public static final String PRODUCT_PAGE = "product-page";

  private CacheNames() {
    throw new AssertionError("utility class");
  }
}
