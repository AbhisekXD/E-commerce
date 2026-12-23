package com.shop.common.event;

import java.math.BigDecimal;

/** Full snapshot of a product, so consumers never have to read back. Higher version wins. */
public record ProductChangedEvent(Long productId, String slug, String name, Long categoryId, String categoryName, boolean active,
    BigDecimal minPrice, BigDecimal maxPrice, String description, String imageUrl, long version) implements DomainEvent {

  @Override
  public String topic() {
    return "shop.catalog.v1";
  }

  @Override
  public String aggregateId() {
    return String.valueOf(productId);
  }
}
