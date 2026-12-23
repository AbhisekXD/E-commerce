package com.shop.inventory.domain;

import com.shop.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Audit record of a manual stock change. */
@Entity
@Table(name = "stock_adjustments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockAdjustment extends TenantEntity {

  @Column(nullable = false, updatable = false)
  private Long variantId;

  @Column(nullable = false, updatable = false)
  private int delta;

  @Column(nullable = false, updatable = false)
  private int availableAfter;

  @Column(nullable = false, updatable = false)
  private String reason;

  @Column(nullable = false, updatable = false)
  private String adjustedBy;

  public static StockAdjustment of(Inventory after, int delta, String reason, String adjustedBy) {
    var a = new StockAdjustment();
    a.variantId = after.getVariantId();
    a.delta = delta;
    a.availableAfter = after.getAvailable();
    a.reason = reason;
    a.adjustedBy = adjustedBy;
    return a;
  }
}
