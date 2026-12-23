package com.shop.order.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.shop.order.domain.Order;
import com.shop.order.domain.OrderStatus;
import com.shop.order.domain.ShippingAddress;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** {@code customerEmail} is present only for the seller. */
public record OrderResponse(Long id, OrderStatus status, String paymentMethod, BigDecimal total, String currency,
    List<Line> lines, ShippingAddress shippingAddress, Instant createdAt,
    @JsonInclude(JsonInclude.Include.NON_NULL) String customerEmail) {

  public record Line(Long variantId, String productName, String variantLabel, BigDecimal unitPrice, int quantity) {}

  static OrderResponse forBuyer(Order o) {
    return of(o, null);
  }

  static OrderResponse forSeller(Order o) {
    return of(o, o.getCustomerEmail());
  }

  private static OrderResponse of(Order o, String email) {
    var lines = o.getLines().stream().map(l -> new Line(l.getVariantId(), l.getProductName(), l.getVariantLabel(),
        l.getUnitPrice(), l.getQuantity())).toList();
    return new OrderResponse(o.getId(), o.getStatus(), o.getPaymentMethod(), o.getTotal(), o.getCurrency(), lines,
        o.getShippingAddress(), o.getCreatedAt(), email);
  }
}
