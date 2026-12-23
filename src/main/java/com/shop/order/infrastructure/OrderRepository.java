package com.shop.order.infrastructure;

import com.shop.order.domain.Order;
import com.shop.order.domain.OrderStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface OrderRepository extends JpaRepository<Order, Long> {

  Optional<Order> findByCustomerIdAndIdempotencyKey(Long customerId, String idempotencyKey);

  Optional<Order> findByIdAndCustomerId(Long id, Long customerId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select o from Order o where o.id = :id")
  Optional<Order> lockById(@Param("id") Long id);

  /** Keyset pagination: deep pages cost the same as the first. */
  @Query("""
      select o from Order o
      where o.customerId = :customerId
        and (o.createdAt < :before or (o.createdAt = :before and o.id < :beforeId))
      order by o.createdAt desc, o.id desc""")
  List<Order> history(@Param("customerId") Long customerId, @Param("before") Instant before,
      @Param("beforeId") Long beforeId, Limit limit);

  Page<Order> findAllByOrderByCreatedAtDescIdDesc(Pageable page);

  Page<Order> findByStatusOrderByCreatedAtDescIdDesc(OrderStatus status, Pageable page);

  /** Declared query methods get no transaction of their own, and without one no shop is set for RLS. */
  @Transactional(readOnly = true)
  @Query("select o.id from Order o where o.status = :status and o.createdAt < :before order by o.createdAt")
  List<Long> findIdsOlderThan(@Param("status") OrderStatus status, @Param("before") Instant before, Limit limit);
}
