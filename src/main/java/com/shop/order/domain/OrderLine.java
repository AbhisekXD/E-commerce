package com.shop.order.domain;

import com.shop.common.domain.TenantEntity;
import com.shop.common.util.MoneyUtils;
import com.shop.common.util.Preconditions;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Name, label and price are copies, so later catalog edits do not change history. */
@Entity
@Table(name = "order_lines")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderLine extends TenantEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "order_id", updatable = false)
  private Order order;

  @Column(nullable = false, updatable = false)
  private Long variantId;

  @Column(nullable = false, updatable = false)
  private String productName;

  @Column(nullable = false, updatable = false)
  private String variantLabel;

  @Column(nullable = false, updatable = false, precision = 12, scale = 2)
  private BigDecimal unitPrice;

  @Column(nullable = false, updatable = false)
  private int quantity;

  public OrderLine(Long variantId, String productName, String variantLabel, BigDecimal unitPrice, int quantity) {
    this.variantId = variantId;
    this.productName = productName;
    this.variantLabel = variantLabel == null ? "" : variantLabel;
    this.unitPrice = MoneyUtils.normalize(unitPrice);
    this.quantity = Preconditions.requirePositive(quantity, "Quantity");
  }

  void attachTo(Order owner) {
    this.order = owner;
  }

  public BigDecimal subtotal() {
    return MoneyUtils.multiply(unitPrice, quantity);
  }
}
