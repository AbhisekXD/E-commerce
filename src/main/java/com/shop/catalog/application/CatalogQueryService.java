package com.shop.catalog.application;

import com.shop.catalog.application.port.CatalogQueryPort;
import com.shop.catalog.domain.Product;
import com.shop.catalog.domain.ProductVariant;
import com.shop.catalog.infrastructure.VariantRepository;
import com.shop.media.application.port.MediaQueryPort;
import com.shop.media.application.port.MediaQueryPort.ImageRef;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class CatalogQueryService implements CatalogQueryPort {

  private final VariantRepository variants;
  private final MediaQueryPort media;

  @Override
  @Transactional(readOnly = true)
  public Map<Long, VariantSnapshot> variants(Collection<Long> variantIds) {
    if (variantIds.isEmpty()) {
      return Map.of();
    }
    List<ProductVariant> found = variants.findWithDetails(variantIds);
    var images = media.imagesOf(found.stream().map(v -> v.getProduct().getId()).distinct().toList());
    return found.stream().map(v -> snapshot(v, images.getOrDefault(v.getProduct().getId(), List.of())))
        .collect(Collectors.toMap(VariantSnapshot::variantId, s -> s));
  }

  private static VariantSnapshot snapshot(ProductVariant v, List<ImageRef> images) {
    Product p = v.getProduct();
    return new VariantSnapshot(v.getId(), p.getId(), p.getSlug(), p.getName(), v.label(), v.getSku(), v.getPrice(),
        v.getMrp(), imageFor(v, images), v.isActive() && p.isActive());
  }

  /** The picture of the variant's own colour, or else the first picture of the product. */
  private static String imageFor(ProductVariant v, List<ImageRef> images) {
    var own = v.optionValueIds();
    return images.stream().filter(i -> i.optionValueId() != null && own.contains(i.optionValueId())).findFirst()
        .or(() -> images.stream().findFirst()).map(ImageRef::url).orElse(null);
  }
}
