package com.shop.inventory.infrastructure;

import com.shop.inventory.domain.Availability;
import com.shop.inventory.domain.Inventory;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface InventoryRepository extends JpaRepository<Inventory, Long> {

  /** Always in ascending variant id order, so two orders for the same items cannot deadlock. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
  @Query("select i from Inventory i where i.variantId in :ids order by i.variantId")
  List<Inventory> lockAllByVariantIds(@Param("ids") Collection<Long> ids);

  @Transactional(readOnly = true)
  Optional<Inventory> findByVariantId(Long variantId);

  @Query("select new com.shop.inventory.domain.Availability(i.variantId, i.available) from Inventory i "
      + "where i.variantId in :ids")
  List<Availability> findAvailability(@Param("ids") Collection<Long> ids);

  // Called by jobs without a transaction of their own; the tenant is only set on a connection inside one.
  @Transactional(readOnly = true)
  @Query("select new com.shop.inventory.domain.Availability(i.variantId, i.available) from Inventory i order by i.id")
  Slice<Availability> findAllAvailability(Pageable page);

  long countByAvailableLessThanEqualAndRetiredFalse(int max);

  Page<Inventory> findByRetiredFalse(Pageable page);

  @Modifying
  @Query("update Inventory i set i.retired = true where i.productId = :productId")
  void retire(@Param("productId") Long productId);

  @Query("select i from Inventory i where i.available <= :max and i.retired = false")
  Page<Inventory> findUpTo(@Param("max") int max, Pageable page);
}
