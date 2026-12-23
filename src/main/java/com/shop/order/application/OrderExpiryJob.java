package com.shop.order.application;

import com.shop.order.domain.OrderStatus;
import com.shop.order.infrastructure.OrderRepository;
import com.shop.tenant.application.TenantTasks;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Closes orders nobody paid for. Safe on several nodes at once: each order is locked and checked
 * again before it is changed, so no cluster-wide lock is needed.
 */
@Component
@RequiredArgsConstructor
@Slf4j
class OrderExpiryJob {

  private static final int BATCH = 200;

  private final TenantTasks shops;
  private final OrderRepository orders;
  private final OrderService service;
  private final OrderProperties properties;
  private final Clock clock;

  @Scheduled(initialDelayString = "${app.orders.expiry-interval:PT1M}",
      fixedDelayString = "${app.orders.expiry-interval:PT1M}")
  void run() {
    shops.forEachShop("order-expiry", this::expireForCurrentShop);
  }

  void expireForCurrentShop() {
    List<Long> overdue = orders.findIdsOlderThan(
        OrderStatus.PENDING_PAYMENT, clock.instant().minus(properties.paymentWindow()), Limit.of(BATCH));
    for (Long id : overdue) {
      try {
        service.expire(id);
      } catch (RuntimeException e) {
        log.warn("Could not expire order {}", id, e); // retried on the next run
      }
    }
  }
}
