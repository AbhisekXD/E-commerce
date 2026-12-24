package com.shop.order.domain;

import com.shop.common.domain.TenantEntity;
import com.shop.common.exception.BusinessException;
import com.shop.common.util.MoneyUtils;
import com.shop.common.util.Preconditions;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Singular;

@Entity
@Table(name = "orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order extends TenantEntity {

  private static final String CASH_ON_DELIVERY = "COD";

  @Column(nullable = false, updatable = false)
  private Long customerId;

  @Column(nullable = false, updatable = false)
  private UUID customerSubject;

  @Column(nullable = false, updatable = false)
  private String customerEmail;

  @Column(nullable = false, updatable = false)
  private String idempotencyKey;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private OrderStatus status;

  private String paymentMethod;

  @Column(nullable = false, updatable = false, precision = 12, scale = 2)
  private BigDecimal total;

  @Column(nullable = false, updatable = false, columnDefinition = "bpchar(3)")
  private String currency;

  @Embedded
  private ShippingAddress shippingAddress;

  @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("id")
  private List<OrderLine> lines = new ArrayList<>();

  @Builder
  private Order(Long customerId, UUID customerSubject, String customerEmail, String idempotencyKey,
      ShippingAddress shippingAddress, @Singular List<OrderLine> lines) {
    this.customerId = Objects.requireNonNull(customerId);
    this.customerSubject = Objects.requireNonNull(customerSubject);
    this.customerEmail = Objects.requireNonNull(customerEmail);
    this.idempotencyKey = Objects.requireNonNull(idempotencyKey);
    this.shippingAddress = Objects.requireNonNull(shippingAddress);
    Preconditions.check(!lines.isEmpty(), "An order needs at least one line");
    lines.forEach(line -> {
      line.attachTo(this);
      this.lines.add(line);
    });
    this.total = MoneyUtils.sum(lines.stream().map(OrderLine::subtotal).toList());
    this.currency = MoneyUtils.DEFAULT_CURRENCY;
    this.status = OrderStatus.PENDING_PAYMENT;
  }

  /** Changes only the status. Use OrderTransitions, which also handles stock, payment and events. */
  public void moveTo(OrderStatus target) {
    if (!status.canMoveTo(target) || !fitsPayment(target)) {
      throw new BusinessException("An order that is %s cannot become %s".formatted(status, target));
    }
    this.status = target;
  }

  /** Before the parcel leaves, cash has not been collected, so there is nothing to refund. Online money must go back. */
  private boolean fitsPayment(OrderStatus target) {
    if (status != OrderStatus.PAID) {
      return true;
    }
    return target != (CASH_ON_DELIVERY.equals(paymentMethod) ? OrderStatus.REFUNDED : OrderStatus.CANCELLED);
  }

  public void paidWith(String method) {
    this.paymentMethod = method;
  }

  public List<OrderLine> getLines() {
    return Collections.unmodifiableList(lines);
  }

  /** Scoped to the customer: two customers may send the same idempotency key. */
  public String gateKey() {
    return gateKey(customerId, idempotencyKey);
  }

  public static String gateKey(Long customerId, String idempotencyKey) {
    return customerId + ":" + idempotencyKey;
  }
}
