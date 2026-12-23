package com.shop.cart.application;

import com.shop.cart.application.port.CartCheckoutPort;
import com.shop.cart.domain.Cart;
import com.shop.cart.domain.CartItem;
import com.shop.cart.infrastructure.CartItemRepository;
import com.shop.cart.infrastructure.CartRepository;
import com.shop.catalog.application.port.CatalogQueryPort;
import com.shop.catalog.application.port.CatalogQueryPort.VariantSnapshot;
import com.shop.common.exception.ConflictException;
import com.shop.common.exception.NotFoundException;
import com.shop.common.tenant.TenantContext;
import com.shop.common.util.MoneyUtils;
import com.shop.common.util.Preconditions;
import com.shop.inventory.application.port.StockQueryPort;
import com.shop.inventory.application.port.StockStatus;
import com.shop.inventory.domain.InsufficientStockException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every change locks the customer's cart row first, so two tabs cannot lose each other's updates and
 * checkout sees a stable cart. Prices are never stored here; they come from the catalog on each read.
 */
@Service
@RequiredArgsConstructor
public class CartService implements CartCheckoutPort {

  static final int MAX_LINES = 50;

  private final CartRepository carts;
  private final CartItemRepository items;
  private final CatalogQueryPort catalog;
  private final StockQueryPort stock;

  @Transactional(readOnly = true)
  public CartView view(Long customerId) {
    return view(customerId, carts.findByCustomerId(customerId).map(Cart::getRevision).orElse(0L));
  }

  /** Adds to what is already in the cart. */
  @Transactional
  public CartView add(Long customerId, Long variantId, int quantity) {
    Cart cart = lock(customerId);
    VariantSnapshot variant = catalog.variants(List.of(variantId)).get(variantId);
    if (variant == null) {
      throw new NotFoundException("Variant", variantId);
    }
    Preconditions.check(variant.sellable(), variant.productName() + " is no longer available");

    var existing = items.findByCustomerIdAndVariantId(customerId, variantId);
    int wanted = existing.map(CartItem::getQuantity).orElse(0) + quantity;
    if (existing.isPresent()) {
      existing.get().changeTo(wanted);
    } else {
      Preconditions.check(items.findByCustomerIdOrderById(customerId).size() < MAX_LINES, "The cart is full");
      items.save(new CartItem(customerId, variantId, wanted));
    }
    requireStock(variantId, wanted);
    return changed(cart);
  }

  /** {@code version} is the cart the client was looking at; an older one is rejected. */
  @Transactional
  public CartView changeQuantity(Long customerId, Long variantId, int quantity, long version) {
    Cart cart = lock(customerId);
    if (cart.getRevision() != version) {
      throw new ConflictException("The cart was changed elsewhere");
    }
    CartItem item = Preconditions.requireFound(
        items.findByCustomerIdAndVariantId(customerId, variantId), "Cart item", variantId);
    boolean increases = quantity > item.getQuantity();
    item.changeTo(quantity);
    if (increases) { // going down must stay possible when stock has dropped below the old quantity
      requireStock(variantId, quantity);
    }
    return changed(cart);
  }

  /** Removing an item that is already gone is not an error. */
  @Transactional
  public CartView remove(Long customerId, Long variantId) {
    Cart cart = lock(customerId);
    var item = items.findByCustomerIdAndVariantId(customerId, variantId);
    if (item.isEmpty()) {
      return view(customerId, cart.getRevision());
    }
    items.delete(item.get());
    return changed(cart);
  }

  @Override
  @Transactional(readOnly = true)
  public SortedMap<Long, Integer> quantities(Long customerId) {
    return byVariant(items.findByCustomerIdOrderById(customerId));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public SortedMap<Long, Integer> takeAll(Long customerId) {
    Cart cart = lock(customerId);
    List<CartItem> content = items.findByCustomerIdOrderById(customerId);
    if (!content.isEmpty()) {
      items.deleteAllInBatch(content);
      cart.changed();
    }
    return byVariant(content);
  }

  private Cart lock(Long customerId) {
    carts.createIfAbsent(TenantContext.require().value(), customerId);
    return carts.lockByCustomerId(customerId).orElseThrow(() -> new NotFoundException("Cart", customerId));
  }

  /** A hint for the buyer. The binding check is the row lock at checkout. */
  private void requireStock(Long variantId, int wanted) {
    int left = stock.availableFor(List.of(variantId)).getOrDefault(variantId, 0);
    if (left < wanted) {
      throw new InsufficientStockException(variantId, wanted, Math.max(left, 0));
    }
  }

  private CartView changed(Cart cart) {
    cart.changed();
    return view(cart.getCustomerId(), cart.getRevision());
  }

  private CartView view(Long customerId, long revision) {
    Map<Long, Integer> quantities = new LinkedHashMap<>();
    items.findByCustomerIdOrderById(customerId).forEach(i -> quantities.put(i.getVariantId(), i.getQuantity()));
    if (quantities.isEmpty()) {
      return new CartView(revision, List.of(), MoneyUtils.sum(List.of()), 0);
    }
    Map<Long, VariantSnapshot> variants = catalog.variants(quantities.keySet());
    Map<Long, Integer> available = stock.availableFor(quantities.keySet());
    List<CartView.Line> lines = quantities.entrySet().stream()
        .filter(e -> variants.containsKey(e.getKey()))
        .map(e -> line(variants.get(e.getKey()), e.getValue(), available.getOrDefault(e.getKey(), 0)))
        .toList();
    List<CartView.Line> buyable = lines.stream().filter(CartView.Line::sellable).toList();
    return new CartView(revision, lines, MoneyUtils.sum(buyable.stream().map(CartView.Line::lineTotal).toList()),
        buyable.stream().mapToInt(CartView.Line::quantity).sum());
  }

  private static CartView.Line line(VariantSnapshot v, int quantity, int available) {
    return new CartView.Line(v.variantId(), v.productId(), v.productSlug(), v.productName(), v.label(), v.imageUrl(),
        v.price(), v.mrp(), quantity, MoneyUtils.multiply(v.price(), quantity), StockStatus.of(available),
        v.sellable());
  }

  private static SortedMap<Long, Integer> byVariant(List<CartItem> content) {
    var result = new TreeMap<Long, Integer>();
    content.forEach(i -> result.put(i.getVariantId(), i.getQuantity()));
    return result;
  }
}
