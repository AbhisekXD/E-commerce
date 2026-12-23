package com.shop.search.application;

import com.shop.catalog.application.ProductCard;
import com.shop.catalog.application.ProductListService;
import com.shop.search.application.ProductIndex.Hits;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

/**
 * The index decides what matches and in which order; the catalog supplies price and stock, so a
 * result is never older than the product page it links to.
 */
@Service
@RequiredArgsConstructor
public class ProductSearchService {

  /** Elasticsearch refuses deeper paging, and nobody reads that far. */
  private static final int MAX_RESULTS = 10_000;

  private final ProductIndex index;
  private final ProductListService catalog;

  public Page<ProductCard> search(String text, Long categoryId, Pageable page) {
    if (page.getOffset() + page.getPageSize() > MAX_RESULTS) {
      return new PageImpl<>(List.of(), page, MAX_RESULTS);
    }
    Hits hits = index.search(text, categoryId, (int) page.getOffset(), page.getPageSize());
    // A product switched off a moment ago may still be in the index; the catalog leaves it out.
    return new PageImpl<>(catalog.cards(hits.productIds()), page, Math.min(hits.total(), MAX_RESULTS));
  }
}
