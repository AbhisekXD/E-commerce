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
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The part of a product page that only changes with a ProductChangedEvent, so it can be cached. */
@Component
@RequiredArgsConstructor
public class ProductPageLoader {

  public record StaticPage(Long id, String slug, String name, Long categoryId, List<OptionView> options,
      List<StaticVariant> variants, ContentView content) {}

  public record StaticVariant(Long id, String sku, List<Long> optionValueIds, BigDecimal price, BigDecimal mrp) {}

  private final ProductRepository products;
  private final ProductContentPort content;
  private final MediaQueryPort media;

  @Transactional(readOnly = true)
  public StaticPage load(String slug) {
    Product p = Preconditions.requireFound(products.findBySlugAndActiveTrue(slug), "Product", slug);
    var variants = p.activeVariants().stream()
        .map(v -> new StaticVariant(v.getId(), v.getSku(), v.optionValueIds(), v.getPrice(), v.getMrp())).toList();
    return new StaticPage(p.getId(), p.getSlug(), p.getName(), p.getCategoryId(), Options.of(p), variants, contentOf(p));
  }

  private ContentView contentOf(Product p) {
    var text = content.find(p.getId()).orElse(new Content(null, Map.of()));
    List<ImageRef> images = media.imagesOf(List.of(p.getId())).getOrDefault(p.getId(), List.of());
    var byValue = images.stream().filter(i -> i.optionValueId() != null).collect(Collectors.groupingBy(
        ImageRef::optionValueId, TreeMap::new, Collectors.mapping(ImageRef::url, Collectors.toList())));
    var general = images.stream().filter(i -> i.optionValueId() == null).map(ImageRef::url).toList();
    return new ContentView(text.description(), text.attributes(), byValue, general);
  }
}
