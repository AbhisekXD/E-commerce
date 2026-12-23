package com.shop.catalog.application;

import com.shop.inventory.application.port.StockStatus;
import java.math.BigDecimal;

/** A product in a list. {@code mrp} belongs to the cheapest variant. */
public record ProductCard(Long id, String slug, String name, Long categoryId, BigDecimal minPrice, BigDecimal maxPrice,
    BigDecimal mrp, String imageUrl, StockStatus stock) {}
