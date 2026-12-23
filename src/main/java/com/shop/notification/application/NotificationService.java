package com.shop.notification.application;

import com.shop.common.event.DomainEvent;
import com.shop.common.event.EventPublisher;
import com.shop.common.event.NotificationCreatedEvent;
import com.shop.common.event.OrderStatusChangedEvent;
import com.shop.common.event.PaymentFailedEvent;
import com.shop.common.exception.NotFoundException;
import com.shop.common.tenant.TenantContext;
import com.shop.notification.domain.Notification;
import com.shop.notification.infrastructure.NotificationRepository;
import com.shop.notification.infrastructure.OrderOwners;
import com.shop.notification.infrastructure.OrderOwners.Owner;
import java.time.Clock;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Tells customers what happened to their orders, and lets them read it later. */
@Service
@RequiredArgsConstructor
public class NotificationService {

  /**
   * PENDING_PAYMENT is missing on purpose: the customer is on the payment page at that moment. PAID
   * also means "confirmed, pay on delivery", so its title says nothing about money. It covers a
   * captured payment too, so PaymentCapturedEvent needs no message of its own.
   */
  private static final Map<String, String> ORDER_TITLES = Map.of(
      "PAID", "Order #%d is confirmed",
      "SHIPPED", "Order #%d is on its way",
      "DELIVERED", "Order #%d was delivered",
      "CANCELLED", "Order #%d was cancelled",
      "EXPIRED", "Order #%d expired because it was not paid in time",
      "REFUNDED", "Order #%d was refunded");

  private final NotificationRepository notifications;
  private final OrderOwners owners;
  private final EventPublisher events;
  private final Clock clock;

  /** Must run in the transaction that records the event as handled. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void on(DomainEvent event) {
    switch (event) {
      case OrderStatusChangedEvent o -> {
        var owner = new Owner(o.customerId(), o.customerSubject());
        owners.remember(o.orderId(), owner);
        String title = ORDER_TITLES.get(o.status());
        if (title != null) {
          notify(owner, "order:" + o.orderId() + ":" + o.status(), title.formatted(o.orderId()), o.orderId());
        }
      }
      case PaymentFailedEvent p -> {
        // Orders and payments are separate topics, so the order may still be on its way: retry then.
        Owner owner = owners.find(p.orderId()).orElseThrow(
            () -> new IllegalStateException("Order " + p.orderId() + " is not known yet"));
        // Attempts share one payment, so the buyer hears about the first decline only.
        boolean mismatch = "AMOUNT_MISMATCH".equals(p.reason());
        String title = mismatch ? "The amount paid for order #%d does not match its total"
            : "A payment attempt for order #%d was declined. You can still try again";
        notify(owner, "payment:" + p.paymentId() + (mismatch ? ":MISMATCH" : ":DECLINED"),
            title.formatted(p.orderId()), p.orderId());
      }
      default -> { /* nothing to tell */ }
    }
  }

  private void notify(Owner owner, String sourceKey, String title, Long orderId) {
    String link = "/orders/" + orderId;
    notifications.insertOnce(TenantContext.require().value(), owner.customerId(), sourceKey, title, link)
        .ifPresent(id -> events.publish(
            new NotificationCreatedEvent(id, owner.customerId(), owner.customerSubject(), title, link)));
  }

  @Transactional(readOnly = true)
  public Page<Notification> list(Long customerId, Pageable page) {
    return notifications.findByCustomerIdOrderByIdDesc(customerId, page);
  }

  @Transactional
  public void markRead(Long customerId, Long id) {
    notifications.findByIdAndCustomerId(id, customerId)
        .orElseThrow(() -> new NotFoundException("Notification", id))
        .markRead(clock.instant());
  }
}
