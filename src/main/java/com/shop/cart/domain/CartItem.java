package com.shop.cart.domain;

import com.shop.common.domain.TenantEntity;
import com.shop.common.util.Preconditions;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "cart_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CartItem extends TenantEntity {

  public static final int MAX_QUANTITY = 20;

  @Column(nullable = false, updatable = false)
  private Long customerId;

  @Column(nullable = false, updatable = false)
  private Long variantId;

  @Column(nullable = false)
  private int quantity;

  public CartItem(Long customerId, Long variantId, int quantity) {
    this.customerId = customerId;
    this.variantId = variantId;
    changeTo(quantity);
  }

  public final void changeTo(int newQuantity) {
    Preconditions.requirePositive(newQuantity, "Quantity");
    Preconditions.check(newQuantity <= MAX_QUANTITY, "At most %d of one item per order".formatted(MAX_QUANTITY));
    this.quantity = newQuantity;
  }
}
