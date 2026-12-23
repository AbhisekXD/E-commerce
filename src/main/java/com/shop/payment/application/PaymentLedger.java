package com.shop.payment.application;

import com.shop.common.event.EventPublisher;
import com.shop.common.event.PaymentCapturedEvent;
import com.shop.common.event.PaymentFailedEvent;
import com.shop.common.exception.NotFoundException;
import com.shop.common.tenant.TenantContext;
import com.shop.common.util.MoneyUtils;
import com.shop.common.util.Preconditions;
import com.shop.order.application.port.OrderPaymentPort;
import com.shop.order.application.port.OrderPaymentPort.PayableOrder;
import com.shop.payment.domain.Payment;
import com.shop.payment.domain.PaymentMethod;
import com.shop.payment.domain.PaymentStatus;
import com.shop.payment.infrastructure.PaymentRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The database side of payments. No method here talks to a gateway. The order row is always locked
 * before the payment row is read, so a webhook, a cancel and the expiry job cannot overlap.
 */
@Component
@Slf4j
@RequiredArgsConstructor
class PaymentLedger {

  private final PaymentRepository payments;
  private final OrderPaymentPort orders;
  private final EventPublisher events;
  private final MeterRegistry metrics;
  private final Clock clock;

  /** An unfinished attempt with the same method is reused, so a double click does not open two. */
  @Transactional
  public Payment open(Long customerId, Long orderId, PaymentMethod method, boolean payOnDelivery) {
    PayableOrder order = orders.lock(orderId);
    if (!order.customerId().equals(customerId)) {
      throw new NotFoundException("Order", orderId);
    }
    Optional<Payment> unfinished = payments.findByOrderIdAndMethodAndStatus(orderId, method, PaymentStatus.PENDING);
    if (payOnDelivery && unfinished.isPresent()) {
      return unfinished.get(); // already confirmed by an earlier click
    }
    Preconditions.check(order.awaitingPayment(), "This order can no longer be paid");
    if (unfinished.isPresent()) {
      return unfinished.get();
    }
    Payment payment = Payment.open(orderId, method, MoneyUtils.toMinorUnits(order.total()), order.currency());
    if (payOnDelivery) {
      payment.attachGatewayRef(method + "-" + orderId);
      payments.saveAndFlush(payment);
      orders.confirm(orderId, method.name());
      return payment;
    }
    return payments.saveAndFlush(payment);
  }

  /** Returns the payment with the reference that counts, which may be the one of a parallel request. */
  @Transactional
  public Payment attach(Long paymentId, String gatewayRef) {
    Payment payment = Preconditions.requireFound(payments.findById(paymentId), "Payment", paymentId);
    payment.attachGatewayRef(gatewayRef);
    return payments.saveAndFlush(payment);
  }

  /**
   * Applies what the gateway reported, once. A wrong amount is recorded and committed rather than
   * thrown, because an exception would roll back the record of it.
   */
  @Transactional
  public void apply(PaymentMethod method, GatewayEvent event) {
    if (payments.markProcessed(TenantContext.require().value(), method.name(), event.eventId(), clock.instant()) == 0) {
      log.info("Payment event {} was already handled", event.eventId());
      return;
    }
    Optional<Long> orderId = payments.findOrderId(method, event.gatewayRef());
    if (orderId.isEmpty()) { // e.g. the shop uses the same gateway account elsewhere
      log.warn("Payment event {} has no matching payment", event.eventId());
      metrics.counter("payment.unmatched").increment();
      return;
    }
    PayableOrder order = orders.lock(orderId.get());
    Payment payment = Preconditions.requireFound(
        payments.findByMethodAndGatewayRef(method, event.gatewayRef()), "Payment", event.gatewayRef());
    if (payment.settled()) {
      log.info("Payment {} is already {}, ignoring event {}", payment.getId(), payment.getStatus(), event.eventId());
      return;
    }
    switch (event.status()) {
      case CAPTURED -> captured(order, payment, event);
      case FAILED -> failed(order, payment, event);
    }
  }

  private void captured(PayableOrder order, Payment payment, GatewayEvent event) {
    if (!order.awaitingPayment()) {
      payment.captureForRefund(event.paymentId(), event.amountMinor(), event.currency());
      log.warn("Order {} was closed before its payment arrived, refund requested", order.id());
      return;
    }
    if (!payment.matches(event.amountMinor(), event.currency())) {
      payment.mismatch(event.paymentId(), event.amountMinor(), event.currency());
      metrics.counter("payment.mismatch").increment();
      log.error("Payment mismatch for order {}, event {}: received {} {}, expected {} {}", order.id(),
          event.eventId(), event.amountMinor(), event.currency(), payment.getExpectedMinor(), payment.getCurrency());
      events.publish(new PaymentFailedEvent(order.id(), payment.getId(), "AMOUNT_MISMATCH"));
      return;
    }
    payment.capture(event.paymentId(), event.amountMinor(), event.currency());
    orders.confirm(order.id(), payment.getMethod().name());
    events.publish(
        new PaymentCapturedEvent(order.id(), payment.getId(), event.amountMinor(), payment.getCurrency()));
  }

  private void failed(PayableOrder order, Payment payment, GatewayEvent event) {
    if (payment.getStatus() == PaymentStatus.FAILED) {
      return;
    }
    payment.fail();
    if (order.awaitingPayment()) {
      orders.paymentFailed(order.id());
    }
    events.publish(new PaymentFailedEvent(order.id(), payment.getId(), event.reason()));
  }

  @Transactional
  public void refunded(Long paymentId) {
    Preconditions.requireFound(payments.findById(paymentId), "Payment", paymentId).refunded();
  }

  /** The gateway confirmed that nothing was paid and the buyer can no longer pay. */
  @Transactional
  public void abandon(Long paymentId) {
    Payment payment = Preconditions.requireFound(payments.findById(paymentId), "Payment", paymentId);
    if (payment.getStatus() == PaymentStatus.PENDING) {
      payment.fail();
    }
  }
}
