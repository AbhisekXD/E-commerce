package com.shop.inventory.application.port;

import java.util.Map;

/** Fast Redis check in front of the row locks. PostgreSQL stays the source of truth. */
public interface StockGate {

  enum Result { ACQUIRED, SOLD_OUT, UNAVAILABLE }

  Result tryAcquire(String gateKey, Map<Long, Integer> quantityByVariant);

  /** Safe to call twice. */
  void release(String gateKey);
}
