package com.shop.payment.infrastructure;

import com.shop.payment.domain.Payment;
import com.shop.payment.domain.PaymentMethod;
import com.shop.payment.domain.PaymentStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

  /** Only the id, so the row itself is read after the order has been locked. */
  @Query("select p.orderId from Payment p where p.method = :method and p.gatewayRef = :ref")
  Optional<Long> findOrderId(@Param("method") PaymentMethod method, @Param("ref") String gatewayRef);

  Optional<Payment> findByMethodAndGatewayRef(PaymentMethod method, String gatewayRef);

  Optional<Payment> findByOrderIdAndMethodAndStatus(Long orderId, PaymentMethod method, PaymentStatus status);

  List<Payment> findByOrderIdOrderById(Long orderId);

  /** Declared query methods get no transaction of their own, and without one no shop is set for RLS. */
  @Transactional(readOnly = true)
  @Query("""
      select p from Payment p where p.status = :status and p.method = :method and p.createdAt < :before
      order by p.createdAt""")
  List<Payment> findUnfinished(@Param("status") PaymentStatus status, @Param("method") PaymentMethod method,
      @Param("before") Instant before, Limit limit);

  /** Returns 0 when the event was handled before. A parallel duplicate waits here for the first to finish. */
  @Modifying
  @Query(value = """
      INSERT INTO processed_webhooks (tenant_id, method, event_id, processed_at)
      VALUES (:tenant, :method, :event, :at) ON CONFLICT DO NOTHING""", nativeQuery = true)
  int markProcessed(@Param("tenant") UUID tenantId, @Param("method") String method, @Param("event") String eventId,
      @Param("at") Instant at);
}
