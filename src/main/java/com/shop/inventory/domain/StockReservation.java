package com.shop.inventory.domain;

import com.shop.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "stock_reservations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockReservation extends TenantEntity {

  @Column(nullable = false, updatable = false)
  private Long orderId;

  @Column(nullable = false, updatable = false)
  private Long variantId;

  @Column(nullable = false, updatable = false)
  private int quantity;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private ReservationStatus status;

  @Column(nullable = false)
  private Instant expiresAt;

  public static StockReservation held(Long orderId, Long variantId, int quantity, Instant expiresAt) {
    var r = new StockReservation();
    r.orderId = orderId;
    r.variantId = variantId;
    r.quantity = quantity;
    r.expiresAt = expiresAt;
    r.status = ReservationStatus.HELD;
    return r;
  }

  /** Held stock is settled once. Committed stock can still come back, also once. */
  public void moveTo(ReservationStatus target) {
    boolean comesBack = status == ReservationStatus.COMMITTED && target == ReservationStatus.RELEASED;
    if (status != ReservationStatus.HELD && !comesBack) {
      throw new IllegalStateException("Reservation is already " + status);
    }
    status = target;
  }
}
