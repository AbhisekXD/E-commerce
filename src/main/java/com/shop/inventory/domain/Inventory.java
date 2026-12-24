package com.shop.inventory.domain;

import com.shop.common.domain.TenantEntity;
import com.shop.common.util.Preconditions;
import com.shop.inventory.application.port.StockStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Stock of one variant: {@code available} can be sold, {@code reserved} waits for payment. */
@Entity
@Table(name = "inventory")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Inventory extends TenantEntity {

  @Column(nullable = false, updatable = false)
  private Long productId;

  @Column(nullable = false, updatable = false)
  private Long variantId;

  @Column(nullable = false)
  private int available;

  @Column(nullable = false)
  private int reserved;

  /** The product was removed. Written only by {@code InventoryRepository.retire}, so a sale in progress cannot undo it. */
  @Column(nullable = false, insertable = false, updatable = false)
  private boolean retired;

  public static Inventory of(Long productId, Long variantId, int initialStock) {
    Preconditions.check(initialStock >= 0, "Initial stock cannot be negative");
    var row = new Inventory();
    row.productId = productId;
    row.variantId = variantId;
    row.available = initialStock;
    return row;
  }

  public StockStatus status() {
    return StockStatus.of(available);
  }

  public void reserve(int quantity) {
    Preconditions.requirePositive(quantity, "Quantity");
    if (available < quantity) {
      throw new InsufficientStockException(variantId, quantity, available);
    }
    available -= quantity;
    reserved += quantity;
  }

  public void release(int quantity) {
    takeFromReserved(quantity);
    available += quantity;
  }

  /** The units have been paid for and leave the shop. */
  public void commit(int quantity) {
    takeFromReserved(quantity);
  }

  /** Stock counted in or out by hand, or returned from an order. */
  public void adjust(int delta) {
    Preconditions.check(delta != 0, "Change cannot be zero");
    long after = (long) available + delta;
    Preconditions.check(after >= 0, "Only %d in stock".formatted(available));
    Preconditions.check(after <= Integer.MAX_VALUE, "Stock is too large");
    available = (int) after;
  }

  private void takeFromReserved(int quantity) {
    if (quantity <= 0 || quantity > reserved) {
      throw new IllegalStateException(
          "Variant %d: cannot take %d of %d reserved".formatted(variantId, quantity, reserved));
    }
    reserved -= quantity;
  }
}
