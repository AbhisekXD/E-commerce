package com.shop.wishlist.application;

import com.shop.cart.application.CartService;
import com.shop.cart.application.CartView;
import com.shop.catalog.application.port.CatalogQueryPort;
import com.shop.common.exception.NotFoundException;
import com.shop.common.tenant.TenantContext;
import com.shop.common.util.Preconditions;
import com.shop.inventory.application.port.StockQueryPort;
import com.shop.inventory.application.port.StockStatus;
import com.shop.wishlist.domain.WishlistItem;
import com.shop.wishlist.infrastructure.WishlistRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class WishlistService {

  static final int MAX_ITEMS = 200;

  private final WishlistRepository wishlist;
  private final CatalogQueryPort catalog;
  private final StockQueryPort stock;
  private final CartService cart;

  public record Item(Long variantId, Long productId, String productSlug, String productName, String label,
      String imageUrl, BigDecimal price, BigDecimal mrp, StockStatus stock, boolean sellable, Instant addedAt) {}

  /** Newest first. */
  @Transactional(readOnly = true)
  public List<Item> list(Long customerId) {
    List<WishlistItem> saved = wishlist.findByCustomerIdOrderByIdDesc(customerId);
    if (saved.isEmpty()) {
      return List.of();
    }
    List<Long> ids = saved.stream().map(WishlistItem::getVariantId).toList();
    var variants = catalog.variants(ids);
    var available = stock.availableFor(ids);
    return saved.stream().filter(w -> variants.containsKey(w.getVariantId())).map(w -> {
      var v = variants.get(w.getVariantId());
      return new Item(v.variantId(), v.productId(), v.productSlug(), v.productName(), v.label(), v.imageUrl(),
          v.price(), v.mrp(), StockStatus.of(available.getOrDefault(v.variantId(), 0)), v.sellable(), w.getCreatedAt());
    }).toList();
  }

  /** Saving the same item twice changes nothing. */
  @Transactional
  public List<Item> add(Long customerId, Long variantId) {
    if (!catalog.variants(List.of(variantId)).containsKey(variantId)) {
      throw new NotFoundException("Variant", variantId);
    }
    int added = wishlist.addIfAbsent(TenantContext.require().value(), customerId, variantId);
    Preconditions.check(added == 0 || wishlist.countByCustomerId(customerId) <= MAX_ITEMS, "The wishlist is full");
    return list(customerId);
  }

  @Transactional
  public void remove(Long customerId, Long variantId) {
    wishlist.remove(customerId, variantId);
  }

  /** Both changes happen, or neither: a sold-out item stays on the wishlist. */
  @Transactional
  public CartView moveToCart(Long customerId, Long variantId) {
    if (wishlist.remove(customerId, variantId) == 0) {
      throw new NotFoundException("Wishlist item", variantId);
    }
    return cart.add(customerId, variantId, 1);
  }
}
