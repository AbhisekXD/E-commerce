package com.shop.catalog.infrastructure;

import com.shop.catalog.domain.ProductVariant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VariantRepository extends JpaRepository<ProductVariant, Long> {

  @Query("select v from ProductVariant v join fetch v.product left join fetch v.optionValues where v.id in :ids")
  List<ProductVariant> findWithDetails(@Param("ids") Collection<Long> ids);

  @Query("select v from ProductVariant v where v.product.id in :productIds order by v.id")
  List<ProductVariant> findByProducts(@Param("productIds") Collection<Long> productIds);

  @Query("select v.sku from ProductVariant v where v.sku in :skus and v.deletedAt is null order by v.sku limit 1")
  Optional<String> findFirstUsedSku(@Param("skus") Collection<String> skus);
}
