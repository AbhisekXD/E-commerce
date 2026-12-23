package com.shop.search.application;

import com.shop.catalog.application.port.ProductCardPort;
import com.shop.catalog.application.port.ProductCardPort.ProductCard;
import com.shop.search.application.ProductIndex.Hit;
import com.shop.search.application.ProductIndex.Hits;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

/**
 * The index decides what matches and in which order; the catalog supplies price and stock, so a
 * result is never older than the product page it links to.
 */
@Service
public class ProductSearchService {

  /** Elasticsearch refuses deeper paging, and nobody reads that far. */
  private static final int MAX_RESULTS = 10_000;

  private final ProductIndex index;
  private final ObjectProvider<ProductCardPort> catalog;

  ProductSearchService(ProductIndex index, ObjectProvider<ProductCardPort> catalog) {
    this.index = index;
    this.catalog = catalog;
  }

  public Page<ProductCard> search(String text, Long categoryId, Pageable page) {
    if (page.getOffset() + page.getPageSize() > MAX_RESULTS) {
      return new PageImpl<>(List.of(), page, MAX_RESULTS);
    }
    Hits hits = index.search(text, categoryId, (int) page.getOffset(), page.getPageSize());
    return new PageImpl<>(cards(hits.items()), page, Math.min(hits.total(), MAX_RESULTS));
  }

  private List<ProductCard> cards(List<Hit> hits) {
    ProductCardPort source = catalog.getIfAvailable();
    if (source == null || hits.isEmpty()) {
      return hits.stream().map(ProductSearchService::fromIndex).toList();
    }
    Map<Long, ProductCard> current = source.cards(hits.stream().map(Hit::productId).toList());
    // A product switched off a moment ago may still be in the index: leave it out.
    return hits.stream().map(h -> current.get(h.productId())).filter(Objects::nonNull).toList();
  }

  private static ProductCard fromIndex(Hit h) {
    return new ProductCard(h.productId(), h.slug(), h.name(), h.categoryId(), h.minPrice(), h.maxPrice(), null,
        h.imageUrl(), null);
  }
}
