package com.shop.inventory.application;

import java.util.Map;

/** Sets the gate's counters to what PostgreSQL says. */
public interface StockGateLoader {

  void load(Map<Long, Integer> availableByVariant);
}
