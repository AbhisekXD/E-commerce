package com.shop.search.application;

import com.shop.common.event.ProductChangedEvent;
import java.math.BigDecimal;
import java.util.List;

/** The searchable copy of the catalog. Always limited to the current shop. */
public interface ProductIndex {

  record Hit(Long productId, String slug, String name, Long categoryId, BigDecimal minPrice, BigDecimal maxPrice,
      String imageUrl) {}

  record Hits(List<Hit> items, long total) {}

  /** An older version than the stored one changes nothing. */
  void save(ProductChangedEvent product);

  /** Best matches first. A blank text matches everything. */
  Hits search(String text, Long categoryId, int offset, int limit);
}
