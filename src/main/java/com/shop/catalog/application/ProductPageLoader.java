package com.shop.catalog.application;

import com.shop.catalog.application.ProductPage.ContentView;
import com.shop.catalog.application.ProductPage.OptionView;
import com.shop.catalog.application.port.ProductContentPort;
import com.shop.catalog.application.port.ProductContentPort.Content;
import com.shop.catalog.domain.Product;
import com.shop.catalog.infrastructure.ProductRepository;
import com.shop.common.util.Preconditions;
import com.shop.media.application.port.MediaQueryPort;
import com.shop.media.application.port.MediaQueryPort.ImageRef;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The part of a product page that only changes with a ProductChangedEvent, so it can be cached. */
@Component
@RequiredArgsConstructor
@Slf4j
public class ProductPageLoader {

  /** Not {@code complete} when the description could not be read. Such a page is shown but not cached. */
  public record StaticPage(Long id, String slug, String name, Long categoryId, List<OptionView> options,
      List<StaticVariant> variants, ContentView content, boolean complete) {}

  public record StaticVariant(Long id, String sku, List<Long> optionValueIds, BigDecimal price, BigDecimal mrp) {}

  private final ProductRepository products;
  private final ProductContentPort content;
  private final MediaQueryPort media;

  @Transactional(readOnly = true)
  public StaticPage load(String slug) {
    Product p = Preconditions.requireFound(products.findBySlugAndActiveTrue(slug), "Product", slug);
    var variants = p.activeVariants().stream()
        .map(v -> new StaticVariant(v.getId(), v.getSku(), v.optionValueIds(), v.getPrice(), v.getMrp())).toList();
    Content text = new Content(null, Map.of());
    boolean complete = true;
    try {
      text = content.find(p.getId()).orElse(text);
    } catch (DataAccessException e) { // a product can be sold without its description
      complete = false;
      log.warn("Description of product {} is not available: {}", p.getId(), e.getMessage());
    }
    return new StaticPage(p.getId(), p.getSlug(), p.getName(), p.getCategoryId(), Options.of(p), variants,
        contentOf(p, text), complete);
  }

  private ContentView contentOf(Product p, Content text) {
    List<ImageRef> images = media.imagesOf(List.of(p.getId())).getOrDefault(p.getId(), List.of());
    var byValue = images.stream().filter(i -> i.optionValueId() != null).collect(Collectors.groupingBy(
        ImageRef::optionValueId, TreeMap::new, Collectors.mapping(ImageRef::url, Collectors.toList())));
    var general = images.stream().filter(i -> i.optionValueId() == null).map(ImageRef::url).toList();
    return new ContentView(text.description(), text.attributes(), byValue, general);
  }
}
