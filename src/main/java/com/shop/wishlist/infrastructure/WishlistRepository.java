package com.shop.wishlist.infrastructure;

import com.shop.wishlist.domain.WishlistItem;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WishlistRepository extends JpaRepository<WishlistItem, Long> {

  List<WishlistItem> findByCustomerIdOrderByIdDesc(Long customerId);

  long countByCustomerId(Long customerId);

  @Modifying
  @Query(value = """
      INSERT INTO wishlist_items (tenant_id, customer_id, variant_id) VALUES (:tenant, :customer, :variant)
      ON CONFLICT (tenant_id, customer_id, variant_id) DO NOTHING""", nativeQuery = true)
  int addIfAbsent(@Param("tenant") UUID tenantId, @Param("customer") Long customerId, @Param("variant") Long variantId);

  @Modifying
  @Query("delete from WishlistItem w where w.customerId = :customer and w.variantId = :variant")
  int remove(@Param("customer") Long customerId, @Param("variant") Long variantId);
}
