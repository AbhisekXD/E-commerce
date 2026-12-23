package com.shop.inventory.application.port;

/** Stock figures for the seller's overview. */
public interface StockSummaryPort {

  /** Variants whose stock is low or gone. */
  long lowStockVariants();
}
