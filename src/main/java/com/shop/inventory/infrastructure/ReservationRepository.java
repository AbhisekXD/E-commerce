package com.shop.inventory.infrastructure;

import com.shop.inventory.domain.ReservationStatus;
import com.shop.inventory.domain.StockReservation;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface ReservationRepository extends JpaRepository<StockReservation, Long> {

  /** Locked, so a release and a commit of the same order cannot both see the rows as held. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from StockReservation r where r.orderId = :orderId and r.status = :status order by r.variantId")
  List<StockReservation> lockByOrder(@Param("orderId") Long orderId, @Param("status") ReservationStatus status);

  // Called by jobs without a transaction of their own; the tenant is only set on a connection inside one.
  @Transactional(readOnly = true)
  @Query("select distinct r.orderId from StockReservation r "
      + "where r.status = com.shop.inventory.domain.ReservationStatus.HELD and r.expiresAt < :now")
  List<Long> findExpiredOrderIds(@Param("now") Instant now, Limit limit);
}
