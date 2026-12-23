package com.shop.inventory.application;

import com.shop.common.tenant.TenantContext;
import com.shop.inventory.application.port.ReservationExpiryHandler;
import com.shop.inventory.application.port.StockReservationPort;
import com.shop.inventory.infrastructure.ReservationRepository;
import com.shop.tenant.application.TenantDirectory;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Returns the stock of abandoned checkouts. Safe on several nodes: release is locked and idempotent. */
@Component
@RequiredArgsConstructor
@Slf4j
public class ReservationExpiryJob {

  private static final int BATCH = 500;

  private final TenantDirectory tenants;
  private final ReservationRepository reservations;
  private final StockReservationPort stock;
  private final ObjectProvider<ReservationExpiryHandler> orders;
  private final Clock clock;

  @Scheduled(initialDelayString = "${app.inventory.jobs-initial-delay}",
      fixedDelayString = "${app.inventory.expiry-interval}")
  public void releaseExpired() {
    ReservationExpiryHandler handler = orders.getIfAvailable(() -> stock::release);
    for (var tenant : tenants.allIds()) {
      TenantContext.runAs(tenant, () -> releaseExpiredOfTenant(handler));
    }
  }

  private void releaseExpiredOfTenant(ReservationExpiryHandler handler) {
    try {
      for (Long orderId : reservations.findExpiredOrderIds(clock.instant(), Limit.of(BATCH))) {
        expire(handler, orderId);
      }
    } catch (RuntimeException e) {
      log.warn("Could not look for expired reservations", e); // the other shops still get their turn
    }
  }

  private static void expire(ReservationExpiryHandler handler, Long orderId) {
    try {
      handler.expire(orderId);
    } catch (RuntimeException e) {
      log.warn("Could not expire order {}, retrying on the next run", orderId, e);
    }
  }
}
