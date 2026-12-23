package com.shop.cart.application;

/** Buyers see a level, not the exact count. */
public final class StockLabel {

  private static final int LOW = 5;

  private StockLabel() {
    throw new AssertionError("utility class");
  }

  public static String of(int available) {
    if (available <= 0) {
      return "OUT_OF_STOCK";
    }
    return available <= LOW ? "LOW_STOCK" : "IN_STOCK";
  }
}
