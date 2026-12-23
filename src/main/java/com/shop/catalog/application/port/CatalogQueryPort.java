package com.shop.catalog.application.port;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;

/** What other modules may know about sellable items. */
public interface CatalogQueryPort {

  /** {@code sellable} is false when the variant or its product is switched off. */
  record VariantSnapshot(Long variantId, Long productId, String productSlug, String productName, String label,
      String sku, BigDecimal price, BigDecimal mrp, String imageUrl, boolean sellable) {}

  /** Keyed by variant id. Unknown ids are missing from the result. */
  Map<Long, VariantSnapshot> variants(Collection<Long> variantIds);
}
