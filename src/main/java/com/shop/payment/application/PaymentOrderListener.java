package com.shop.payment.application;

import com.shop.common.event.EventPublisher;
import com.shop.common.event.PaymentCapturedEvent;
import com.shop.order.application.port.OrderTransitionListener;
import com.shop.order.domain.OrderStatus;
import com.shop.payment.domain.Payment;
import com.shop.payment.domain.PaymentMethod;
import com.shop.payment.domain.PaymentStatus;
import com.shop.payment.infrastructure.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Keeps payments in step when the seller delivers or refunds an order. */
@Component
@RequiredArgsConstructor
class PaymentOrderListener implements OrderTransitionListener {

  private final PaymentRepository payments;
  private final EventPublisher events;

  @Override
  public void onTransition(Long orderId, OrderStatus newStatus) {
    if (newStatus == OrderStatus.DELIVERED) {
      payments.findByOrderIdAndMethodAndStatus(orderId, PaymentMethod.COD, PaymentStatus.PENDING)
          .ifPresent(this::cashCollected);
    } else if (newStatus == OrderStatus.REFUNDED) {
      payments.findByOrderIdOrderById(orderId).forEach(PaymentOrderListener::giveBack);
    }
  }

  private void cashCollected(Payment payment) {
    payment.capture(payment.getGatewayRef(), payment.getExpectedMinor(), payment.getCurrency());
    events.publish(new PaymentCapturedEvent(
        payment.getOrderId(), payment.getId(), payment.getExpectedMinor(), payment.getCurrency()));
  }

  private static void giveBack(Payment payment) {
    if (payment.getMethod() == PaymentMethod.COD) {
      if (payment.getStatus() == PaymentStatus.CAPTURED) {
        payment.refunded(); // the seller hands the cash back
      } else if (payment.getStatus() == PaymentStatus.PENDING) {
        payment.fail(); // called off before delivery, no money was taken
      }
    } else if (payment.getStatus() == PaymentStatus.CAPTURED) {
      payment.requestRefund(); // PaymentJobs calls the gateway after this transaction
    }
  }
}
