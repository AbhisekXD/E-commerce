package com.shop.catalog.application.port;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;

/** Current list data of products, so search results never show an old price or stock status. */
public interface ProductCardPort {

  record ProductCard(Long id, String slug, String name, Long categoryId, BigDecimal minPrice, BigDecimal maxPrice,
      BigDecimal mrp, String imageUrl, String stock) {}

  /** Keyed by product id. Unknown and inactive products are missing from the result. */
  Map<Long, ProductCard> cards(Collection<Long> productIds);
}
