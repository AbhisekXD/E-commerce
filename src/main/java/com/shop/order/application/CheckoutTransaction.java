package com.shop.order.application;

import com.shop.cart.application.port.CartCheckoutPort;
import com.shop.catalog.application.port.CatalogQueryPort;
import com.shop.catalog.application.port.CatalogQueryPort.VariantSnapshot;
import com.shop.common.exception.ConflictException;
import com.shop.common.security.AuthPrincipal;
import com.shop.common.util.Preconditions;
import com.shop.inventory.application.port.StockReservationPort;
import com.shop.order.domain.Order;
import com.shop.order.domain.OrderLine;
import com.shop.order.domain.ShippingAddress;
import com.shop.order.infrastructure.OrderRepository;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The database part of checkout: everything here commits together or not at all. */
@Component
@RequiredArgsConstructor
class CheckoutTransaction {

  private final OrderRepository orders;
  private final CartCheckoutPort cart;
  private final CatalogQueryPort catalog;
  private final StockReservationPort stock;
  private final OrderTransitions transitions;

  @Transactional(readOnly = true)
  Optional<OrderResponse> find(Long customerId, String idempotencyKey) {
    return orders.findByCustomerIdAndIdempotencyKey(customerId, idempotencyKey).map(OrderResponse::forBuyer);
  }

  /** {@code gated} is what the stock gate was asked for; the cart must still hold exactly that. */
  @Transactional
  OrderResponse place(Long customerId, AuthPrincipal buyer, String idempotencyKey, ShippingAddress address,
      SortedMap<Long, Integer> gated) {
    SortedMap<Long, Integer> wanted = cart.takeAll(customerId); // the cart lock makes parallel checkouts wait here
    Optional<Order> parallel = orders.findByCustomerIdAndIdempotencyKey(customerId, idempotencyKey);
    if (parallel.isPresent()) {
      if (!wanted.isEmpty()) { // items added after that order belong to the next one: roll back the emptying
        throw new ConflictException("This order was just placed");
      }
      return OrderResponse.forBuyer(parallel.get());
    }
    if (!wanted.equals(gated)) {
      throw new ConflictException("The cart was changed during checkout");
    }

    Map<Long, VariantSnapshot> variants = catalog.variants(wanted.keySet());
    var order = Order.builder().customerId(customerId).customerSubject(UUID.fromString(buyer.subject()))
        .customerEmail(buyer.email()).idempotencyKey(idempotencyKey).shippingAddress(address);
    wanted.forEach((variantId, quantity) -> {
      VariantSnapshot v = variants.get(variantId);
      Preconditions.check(v != null && v.sellable(),
          (v == null ? "An item" : v.productName()) + " is no longer available");
      order.line(new OrderLine(variantId, v.productName(), v.label(), v.price(), quantity));
    });
    Order placed = orders.saveAndFlush(order.build());
    stock.reserve(placed.getId(), wanted);
    transitions.announce(placed);
    return OrderResponse.forBuyer(placed);
  }
}
