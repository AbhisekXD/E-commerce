package com.shop.payment.domain;

import com.shop.common.domain.TenantEntity;
import com.shop.common.exception.BusinessException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** One attempt to pay for an order. */
@Entity
@Table(name = "payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment extends TenantEntity {

  @Column(nullable = false, updatable = false)
  private Long orderId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false)
  private PaymentMethod method;

  private String gatewayRef;

  private String gatewayPaymentId;

  @Column(nullable = false, updatable = false)
  private long expectedMinor;

  private Long capturedMinor;

  private String capturedCurrency;

  @Column(nullable = false, updatable = false, columnDefinition = "bpchar(3)")
  private String currency;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private PaymentStatus status;

  public static Payment open(Long orderId, PaymentMethod method, long expectedMinor, String currency) {
    var p = new Payment();
    p.orderId = orderId;
    p.method = method;
    p.expectedMinor = expectedMinor;
    p.currency = currency;
    p.status = PaymentStatus.PENDING;
    return p;
  }

  /** The first reference stays: a parallel request may already have shown it to the buyer. */
  public void attachGatewayRef(String ref) {
    if (gatewayRef == null) {
      this.gatewayRef = ref;
    }
  }

  /** True once money was received, whatever happened to it afterwards. */
  public boolean settled() {
    return status != PaymentStatus.PENDING && status != PaymentStatus.FAILED;
  }

  public boolean matches(long amountMinor, String paidCurrency) {
    return amountMinor == expectedMinor && currency.equals(paidCurrency);
  }

  public void capture(String paymentId, long amountMinor, String paidCurrency) {
    received(PaymentStatus.CAPTURED, paymentId, amountMinor, paidCurrency);
  }

  public void mismatch(String paymentId, long amountMinor, String paidCurrency) {
    received(PaymentStatus.MISMATCH, paymentId, amountMinor, paidCurrency);
  }

  /** Money that arrived after the order was closed goes straight back. */
  public void captureForRefund(String paymentId, long amountMinor, String paidCurrency) {
    received(PaymentStatus.REFUND_PENDING, paymentId, amountMinor, paidCurrency);
  }

  public void fail() {
    move(PaymentStatus.FAILED, Set.of(PaymentStatus.PENDING));
  }

  public void requestRefund() {
    move(PaymentStatus.REFUND_PENDING, Set.of(PaymentStatus.CAPTURED));
  }

  public void refunded() {
    move(PaymentStatus.REFUNDED, Set.of(PaymentStatus.CAPTURED, PaymentStatus.REFUND_PENDING));
  }

  private void received(PaymentStatus target, String paymentId, long amountMinor, String paidCurrency) {
    move(target, Set.of(PaymentStatus.PENDING, PaymentStatus.FAILED)); // a buyer may retry after a failed attempt
    this.gatewayPaymentId = paymentId;
    this.capturedMinor = amountMinor;
    this.capturedCurrency = paidCurrency;
  }

  private void move(PaymentStatus target, Set<PaymentStatus> from) {
    if (!from.contains(status)) {
      throw new BusinessException("A payment that is %s cannot become %s".formatted(status, target));
    }
    this.status = target;
  }
}
