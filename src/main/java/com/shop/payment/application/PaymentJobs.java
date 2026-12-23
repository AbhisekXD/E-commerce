package com.shop.payment.application;

import com.shop.common.tenant.TenantContext;
import com.shop.payment.application.port.PaymentGateway;
import com.shop.payment.domain.Payment;
import com.shop.payment.domain.PaymentStatus;
import com.shop.payment.infrastructure.PaymentRepository;
import com.shop.tenant.application.TenantDirectory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Finds payments whose webhook was lost, and sends refunds. Both may run on several nodes: captured
 * payments are applied once per event id, and a refund first asks the gateway what was already returned.
 */
@Component
@RequiredArgsConstructor
@Slf4j
class PaymentJobs {

  private static final int BATCH = 100;
  /** Webhooks normally arrive within seconds. */
  private static final Duration POLL_AFTER = Duration.ofMinutes(10);
  /** Long after the order expired; a buyer can no longer complete this payment. */
  private static final Duration GIVE_UP_AFTER = Duration.ofDays(1);

  private final TenantDirectory shops;
  private final PaymentGateways gateways;
  private final PaymentLedger ledger;
  private final PaymentRepository payments;
  private final Clock clock;

  @Scheduled(initialDelayString = "${app.payments.job-interval:PT5M}",
      fixedDelayString = "${app.payments.job-interval:PT5M}")
  void run() {
    for (var shop : shops.allIds()) {
      try {
        TenantContext.runAs(shop, () -> gateways.online().forEach(gateway -> {
          reconcile(gateway);
          refund(gateway);
        }));
      } catch (RuntimeException e) {
        log.warn("Payment jobs failed for shop {}", shop, e); // the other shops still get their turn
      }
    }
  }

  void reconcile(PaymentGateway gateway) {
    Instant now = clock.instant();
    each(gateway, PaymentStatus.PENDING, now.minus(POLL_AFTER), payment -> {
      var captured = payment.getGatewayRef() == null ? null : gateway.findCaptured(payment.getGatewayRef());
      if (captured != null && !captured.isEmpty()) {
        captured.forEach(event -> ledger.apply(gateway.method(), event));
      } else if (payment.getCreatedAt().isBefore(now.minus(GIVE_UP_AFTER))) {
        ledger.abandon(payment.getId());
      }
    });
  }

  void refund(PaymentGateway gateway) {
    each(gateway, PaymentStatus.REFUND_PENDING, clock.instant(), payment -> {
      gateway.refund(payment.getGatewayPaymentId(), payment.getCapturedMinor());
      ledger.refunded(payment.getId());
    });
  }

  private void each(PaymentGateway gateway, PaymentStatus status, Instant before, Consumer<Payment> action) {
    for (Payment payment : payments.findUnfinished(status, gateway.method(), before, Limit.of(BATCH))) {
      try {
        action.accept(payment);
      } catch (RuntimeException e) {
        log.warn("Payment {} ({}) could not be processed, retrying later", payment.getId(), status, e);
      }
    }
  }
}
