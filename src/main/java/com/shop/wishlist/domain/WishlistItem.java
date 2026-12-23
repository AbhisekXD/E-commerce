package com.shop.wishlist.domain;

import com.shop.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Rows are inserted with ON CONFLICT DO NOTHING, see the repository. */
@Entity
@Table(name = "wishlist_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WishlistItem extends TenantEntity {

  @Column(nullable = false, updatable = false)
  private Long customerId;

  @Column(nullable = false, updatable = false)
  private Long variantId;
}
