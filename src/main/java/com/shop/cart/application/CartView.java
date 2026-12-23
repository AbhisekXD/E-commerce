package com.shop.cart.application;

import com.shop.inventory.application.port.StockStatus;
import java.math.BigDecimal;
import java.util.List;

/** {@code subtotal} and {@code itemCount} cover only the lines that can be bought. */
public record CartView(long version, List<Line> lines, BigDecimal subtotal, int itemCount) {

  public record Line(Long variantId, Long productId, String productSlug, String productName, String label,
      String imageUrl, BigDecimal unitPrice, BigDecimal mrp, int quantity, BigDecimal lineTotal, StockStatus stock,
      boolean sellable) {}
}
