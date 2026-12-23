package com.shop.order.application;

import com.shop.common.event.EventPublisher;
import com.shop.common.event.OrderStatusChangedEvent;
import com.shop.inventory.application.port.StockGate;
import com.shop.inventory.application.port.StockReservationPort;
import com.shop.order.application.port.OrderTransitionListener;
import com.shop.order.domain.Order;
import com.shop.order.domain.OrderStatus;
import com.shop.order.infrastructure.OrderRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The only place that changes an order's status, so stock, payment and events always follow. */
@Component
@RequiredArgsConstructor
@Slf4j
class OrderTransitions {

  private final OrderRepository orders;
  private final StockReservationPort stock;
  private final StockGate gate;
  private final EventPublisher events;
  private final List<OrderTransitionListener> listeners;

  /** The caller must hold the order's row lock. */
  @Transactional(propagation = Propagation.MANDATORY)
  void apply(Order order, OrderStatus target) {
    order.moveTo(target);
    switch (target) {
      case PAID -> stock.commit(order.getId());
      case CANCELLED, EXPIRED -> {
        stock.release(order.getId());
        returnGateTokensAfterCommit(order.gateKey());
      }
      default -> { /* goods that already left are restocked by the seller, not automatically */ }
    }
    listeners.forEach(l -> l.onTransition(order.getId(), target));
    announce(order);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  void announce(Order order) {
    orders.saveAndFlush(order); // gives the event its version
    events.publish(new OrderStatusChangedEvent(order.getId(), order.getCustomerId(),
        order.getCustomerSubject().toString(), order.getStatus().name(), order.getTotal(), order.getVersion()));
  }

  private void returnGateTokensAfterCommit(String gateKey) {
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override
      public void afterCommit() {
        try {
          gate.release(gateKey);
        } catch (RuntimeException e) {
          log.warn("Stock gate release failed, the reconciler will correct it", e);
        }
      }
    });
  }
}
