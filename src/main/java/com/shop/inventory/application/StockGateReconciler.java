package com.shop.inventory.application;

import com.shop.common.tenant.TenantContext;
import com.shop.common.util.PageUtils;
import com.shop.inventory.domain.Availability;
import com.shop.inventory.infrastructure.InventoryRepository;
import com.shop.tenant.application.TenantDirectory;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * PostgreSQL is the truth and the Redis gate follows it. A decrement in flight may be overwritten for
 * a moment; that only lets a few extra requests through to the row lock, which still rejects them.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class StockGateReconciler {

  private static final int PAGE = 1_000;

  private final TenantDirectory tenants;
  private final InventoryRepository inventory;
  private final StockGateLoader gate;

  @Scheduled(initialDelayString = "${app.inventory.jobs-initial-delay}",
      fixedDelayString = "${app.inventory.reconcile-interval}")
  public void reconcile() {
    for (var tenant : tenants.allIds()) {
      try {
        TenantContext.runAs(tenant, this::reconcileTenant);
      } catch (RuntimeException e) {
        log.warn("Could not reload the stock gate of shop {}", tenant, e);
      }
    }
  }

  private void reconcileTenant() {
    PageUtils.forEachPage(inventory::findAllAvailability, PAGE, rows ->
        gate.load(rows.stream().collect(Collectors.toMap(Availability::variantId, Availability::available))));
  }
}
