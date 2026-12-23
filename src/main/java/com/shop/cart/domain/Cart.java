package com.shop.cart.domain;

import com.shop.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Lock and change counter for one customer's items. */
@Entity
@Table(name = "carts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Cart extends TenantEntity {

  @Column(nullable = false, updatable = false)
  private Long customerId;

  @Column(nullable = false)
  private long revision;

  public void changed() {
    revision++;
  }
}
