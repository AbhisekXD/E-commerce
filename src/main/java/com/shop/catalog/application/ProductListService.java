package com.shop.catalog.application;

import com.shop.catalog.domain.Product;
import com.shop.catalog.domain.ProductVariant;
import com.shop.catalog.infrastructure.ProductRepository;
import com.shop.catalog.infrastructure.VariantRepository;
import com.shop.common.response.PageResponse;
import com.shop.inventory.application.port.StockQueryPort;
import com.shop.inventory.application.port.StockStatus;
import com.shop.media.application.port.MediaQueryPort;
import com.shop.media.application.port.MediaQueryPort.ImageRef;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProductListService {

  private final ProductRepository products;
  private final VariantRepository variants;
  private final StockQueryPort stock;
  private final MediaQueryPort media;

  @Transactional(readOnly = true)
  public PageResponse<ProductCard> list(Long category, ProductSort sort, int page, int size) {
    var request = PageRequest.of(page, size, sort.sort());
    Page<Long> ids = products.findListed(category, request);
    return PageResponse.from(new PageImpl<>(cards(ids.getContent()), request, ids.getTotalElements()));
  }

  /** In the order of the ids. Products that cannot be bought are left out. */
  @Transactional(readOnly = true)
  public List<ProductCard> cards(Collection<Long> productIds) {
    if (productIds.isEmpty()) {
      return List.of();
    }
    Map<Long, Product> byId = products.findAllById(productIds).stream().filter(Product::isActive)
        .collect(Collectors.toMap(Product::getId, Function.identity()));
    Map<Long, List<ProductVariant>> live = variants.findByProducts(productIds).stream()
        .filter(ProductVariant::isActive).collect(Collectors.groupingBy(v -> v.getProduct().getId()));
    Map<Long, Integer> available = stock.availableFor(
        live.values().stream().flatMap(List::stream).map(ProductVariant::getId).toList());
    var images = media.imagesOf(productIds);
    return productIds.stream().map(byId::get).filter(Objects::nonNull).filter(p -> live.containsKey(p.getId()))
        .map(p -> card(p, live.get(p.getId()), available, images.getOrDefault(p.getId(), List.of()))).toList();
  }

  private static ProductCard card(Product p, List<ProductVariant> live, Map<Long, Integer> available,
                                  List<ImageRef> images) {
    var byPrice = Comparator.comparing(ProductVariant::getPrice);
    ProductVariant cheapest = live.stream().min(byPrice).orElseThrow();
    ProductVariant dearest = live.stream().max(byPrice).orElseThrow();
    int best = live.stream().mapToInt(v -> available.getOrDefault(v.getId(), 0)).max().orElse(0);
    return new ProductCard(p.getId(), p.getSlug(), p.getName(), p.getCategoryId(), cheapest.getPrice(),
        dearest.getPrice(), cheapest.getMrp(), images.isEmpty() ? null : images.getFirst().url(), StockStatus.of(best));
  }
}
