package com.shop.payment.application;

import com.shop.common.event.EventPublisher;
import com.shop.common.event.PaymentCapturedEvent;
import com.shop.order.application.port.OrderTransitionListener;
import com.shop.order.domain.OrderStatus;
import com.shop.payment.domain.Payment;
import com.shop.payment.domain.PaymentMethod;
import com.shop.payment.domain.PaymentStatus;
import com.shop.payment.infrastructure.PaymentRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Keeps payments in step when the seller delivers, calls off or refunds an order. */
@Component
@RequiredArgsConstructor
class PaymentOrderListener implements OrderTransitionListener {

  private final PaymentRepository payments;
  private final EventPublisher events;

  @Override
  public void onTransition(Long orderId, OrderStatus newStatus) {
    if (newStatus == OrderStatus.DELIVERED) {
      cashDue(orderId).ifPresent(this::cashCollected);
    } else if (newStatus == OrderStatus.CANCELLED) {
      cashDue(orderId).ifPresent(Payment::fail); // called off before delivery, no money was taken
    } else if (newStatus == OrderStatus.REFUNDED) {
      payments.findByOrderIdOrderById(orderId).forEach(PaymentOrderListener::giveBack);
    }
  }

  private Optional<Payment> cashDue(Long orderId) {
    return payments.findByOrderIdAndMethodAndStatus(orderId, PaymentMethod.COD, PaymentStatus.PENDING);
  }

  private void cashCollected(Payment payment) {
    payment.capture(payment.getGatewayRef(), payment.getExpectedMinor(), payment.getCurrency());
    events.publish(new PaymentCapturedEvent(
        payment.getOrderId(), payment.getId(), payment.getExpectedMinor(), payment.getCurrency()));
  }

  private static void giveBack(Payment payment) {
    if (payment.getStatus() != PaymentStatus.CAPTURED) {
      return;
    }
    if (payment.getMethod() == PaymentMethod.COD) {
      payment.refunded(); // the seller hands the cash back
    } else {
      payment.requestRefund(); // PaymentJobs calls the gateway after this transaction
    }
  }
}
