package com.shop.inventory.application.port;

/** What shoppers may know about stock. The exact count stays private. */
public enum StockStatus {
  IN_STOCK, LOW_STOCK, OUT_OF_STOCK;

  public static final int LOW = 5;

  public static StockStatus of(int available) {
    if (available <= 0) {
      return OUT_OF_STOCK;
    }
    return available <= LOW ? LOW_STOCK : IN_STOCK;
  }
}
