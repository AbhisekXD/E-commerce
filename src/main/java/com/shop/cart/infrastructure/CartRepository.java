package com.shop.cart.infrastructure;

import com.shop.cart.domain.Cart;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CartRepository extends JpaRepository<Cart, Long> {

  Optional<Cart> findByCustomerId(Long customerId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from Cart c where c.customerId = :customerId")
  Optional<Cart> lockByCustomerId(@Param("customerId") Long customerId);

  @Modifying
  @Query(value = "INSERT INTO carts (tenant_id, customer_id) VALUES (:tenant, :customer) ON CONFLICT DO NOTHING",
      nativeQuery = true)
  int createIfAbsent(@Param("tenant") UUID tenantId, @Param("customer") Long customerId);
}
