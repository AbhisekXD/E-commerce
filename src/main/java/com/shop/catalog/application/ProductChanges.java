package com.shop.catalog.application;

import com.shop.catalog.application.port.ProductContentPort;
import com.shop.catalog.application.port.ProductImagePort;
import com.shop.catalog.domain.Category;
import com.shop.catalog.domain.Product;
import com.shop.catalog.domain.ProductVariant;
import com.shop.catalog.infrastructure.CategoryRepository;
import com.shop.catalog.infrastructure.ProductRepository;
import com.shop.common.event.EventPublisher;
import com.shop.common.event.ProductChangedEvent;
import com.shop.common.exception.NotFoundException;
import com.shop.common.util.Preconditions;
import com.shop.media.application.port.MediaQueryPort;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Announces product changes. Every announcement carries a higher version than the one before it. */
@Service
@RequiredArgsConstructor
class ProductChanges implements ProductImagePort {

  private final ProductRepository products;
  private final CategoryRepository categories;
  private final ProductContentPort content;
  private final MediaQueryPort media;
  private final EventPublisher events;
  private final EntityManager em;

  @Override
  @Transactional(readOnly = true)
  public void requireProduct(Long productId, Long optionValueId) {
    if (!products.existsByIdAndDeletedAtIsNull(productId)) {
      throw new NotFoundException("Product", productId);
    }
    Preconditions.check(optionValueId == null || products.hasOptionValue(productId, optionValueId),
        "This option value belongs to another product");
  }

  @Override
  @Transactional
  public void productChanged(Long productId) {
    em.flush();
    // Locked before it is read, or a photo being resized in the background would make the seller's upload fail.
    products.lockRow(productId);
    Product p = Preconditions.requireFound(products.findById(productId), "Product", productId);
    // Price, image and category changes do not touch the product row, so its version is raised explicitly.
    em.lock(p, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
    List<BigDecimal> prices = p.activeVariants().stream().map(ProductVariant::getPrice).toList();
    var images = media.imagesOf(List.of(productId)).getOrDefault(productId, List.of());
    events.publish(new ProductChangedEvent(
        p.getId(), p.getSlug(), p.getName(), p.getCategoryId(),
        p.getCategoryId() == null ? null : categories.findById(p.getCategoryId()).map(Category::getName).orElse(null),
        p.isActive() && !prices.isEmpty(),
        prices.stream().min(Comparator.naturalOrder()).orElse(null),
        prices.stream().max(Comparator.naturalOrder()).orElse(null),
        content.find(productId).map(ProductContentPort.Content::description).orElse(null),
        images.isEmpty() ? null : images.getFirst().url(),
        p.getVersion()));
  }
}
