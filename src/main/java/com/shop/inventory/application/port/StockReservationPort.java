package com.shop.inventory.application.port;

import java.util.Map;

/** Holds, returns and consumes stock for an order. All methods join the caller's transaction. */
public interface StockReservationPort {

  /** Locks rows in ascending variant id order; throws InsufficientStockException and holds nothing on failure. */
  void reserve(Long orderId, Map<Long, Integer> quantityByVariant);

  /** Safe to call twice. */
  void release(Long orderId);

  /** Safe to call twice. */
  void commit(Long orderId);
}
