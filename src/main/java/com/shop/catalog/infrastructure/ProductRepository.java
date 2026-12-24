package com.shop.catalog.infrastructure;

import com.shop.catalog.domain.Product;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface ProductRepository extends JpaRepository<Product, Long> {

  Optional<Product> findBySlugAndActiveTrue(String slug);

  record SlugRow(Long id, String slug) {}

  /** For walking through all slugs of a shop in pages. */
  @Transactional(readOnly = true)
  @Query("select p.id as id, p.slug as slug from Product p where p.id > :lastId order by p.id")
  List<SlugRow> findSlugsAfter(@Param("lastId") Long lastId, Limit limit);

  /** Makes changes to one product wait for each other. NO KEY: a new image row already holds a key lock on it. */
  @Query(value = "SELECT id FROM products WHERE id = :id FOR NO KEY UPDATE", nativeQuery = true)
  Optional<Long> lockRow(@Param("id") Long id);

  boolean existsBySlugAndDeletedAtIsNull(String slug);

  boolean existsByIdAndDeletedAtIsNull(Long id);

  Page<Product> findByDeletedAtIsNull(Pageable page);

  boolean existsByCategoryId(Long categoryId);

  boolean existsByIdAndActiveTrue(Long id);

  @Query("select p.id from Product p where p.categoryId = :categoryId order by p.id")
  List<Long> findIdsByCategory(@Param("categoryId") Long categoryId);

  @Query("select count(v) > 0 from ProductOptionValue v where v.id = :valueId and v.option.product.id = :productId")
  boolean hasOptionValue(@Param("productId") Long productId, @Param("valueId") Long valueId);

  /** Ids of products that can be bought, so the page can be sorted by the lowest price. */
  @Query(value = "select p.id from Product p join p.variants v "
      + "where p.active = true and v.active = true and (:category is null or p.categoryId = :category) group by p.id",
      countQuery = "select count(distinct p.id) from Product p join p.variants v "
          + "where p.active = true and v.active = true and (:category is null or p.categoryId = :category)")
  Page<Long> findListed(@Param("category") Long category, Pageable page);

  /** {@code pattern} is a lower-case LIKE pattern matched against name and SKU. */
  @Query("select p from Product p where p.deletedAt is null and (lower(p.name) like :pattern escape '\\' "
      + "or exists (select 1 from ProductVariant v where v.product = p and lower(v.sku) like :pattern escape '\\'))")
  Page<Product> search(@Param("pattern") String pattern, Pageable page);
}
