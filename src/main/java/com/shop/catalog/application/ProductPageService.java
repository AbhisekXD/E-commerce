package com.shop.catalog.application;

import com.shop.catalog.application.ProductPage.VariantView;
import com.shop.catalog.application.ProductPageLoader.StaticPage;
import com.shop.catalog.application.ProductPageLoader.StaticVariant;
import com.shop.catalog.domain.ProductVariant;
import com.shop.catalog.infrastructure.ProductRepository;
import com.shop.catalog.infrastructure.VariantRepository;
import com.shop.common.bloom.MembershipFilter;
import com.shop.common.cache.CacheNames;
import com.shop.common.cache.TenantCache;
import com.shop.common.exception.NotFoundException;
import com.shop.inventory.application.port.StockQueryPort;
import com.shop.inventory.application.port.StockStatus;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Joins the cacheable page with live stock. */
@Service
@RequiredArgsConstructor
public class ProductPageService {

  /** Changes evict the page; this only bounds how long a missed eviction could matter. */
  private static final Duration PAGE_TTL = Duration.ofMinutes(10);

  private final ProductPageLoader pages;
  private final TenantCache cache;
  private final MembershipFilter slugs;
  private final ProductRepository products;
  private final VariantRepository variants;
  private final StockQueryPort stock;

  public ProductPage get(String slug) {
    if (!slugs.mightContain(slug)) {
      throw new NotFoundException("Product", slug); // made-up address: neither cache nor database is asked
    }
    StaticPage page = cache.get(CacheNames.PRODUCT_PAGE, slug, StaticPage.class, PAGE_TTL, () -> pages.load(slug),
        StaticPage::complete);
    var available = stock.availableFor(page.variants().stream().map(StaticVariant::id).toList());
    List<VariantView> views = page.variants().stream().map(v -> new VariantView(v.id(), v.sku(), v.optionValueIds(),
        v.price(), v.mrp(), StockStatus.of(available.getOrDefault(v.id(), 0)))).toList();
    Long defaultId = views.stream().filter(v -> v.stock() != StockStatus.OUT_OF_STOCK).findFirst()
        .or(() -> views.stream().findFirst()).map(VariantView::id).orElse(null);
    return new ProductPage(page.id(), page.slug(), page.name(), page.categoryId(), page.options(), views, defaultId,
        page.content());
  }

  @Transactional(readOnly = true)
  public Map<Long, StockStatus> stock(Long productId) {
    if (!products.existsByIdAndActiveTrue(productId)) {
      throw new NotFoundException("Product", productId);
    }
    List<Long> ids = variants.findByProducts(List.of(productId)).stream().filter(ProductVariant::isActive)
        .map(ProductVariant::getId).toList();
    var available = stock.availableFor(ids);
    return ids.stream().collect(Collectors.toMap(id -> id, id -> StockStatus.of(available.getOrDefault(id, 0)),
        (a, b) -> a, TreeMap::new));
  }
}
