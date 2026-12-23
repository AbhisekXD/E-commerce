package com.shop.common.event;

/** A variant moved between IN_STOCK, LOW_STOCK and OUT_OF_STOCK. Not sent for every unit sold. */
public record StockStatusChangedEvent(Long productId, Long variantId, String status, long version) implements DomainEvent {

  @Override
  public String topic() {
    return "shop.inventory.v1";
  }

  @Override
  public String aggregateId() {
    return String.valueOf(variantId);
  }
}
