package com.shop.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import com.shop.inventory.application.port.ReservationExpiryHandler;
import com.shop.inventory.application.port.StockReservationPort;
import com.shop.inventory.domain.Availability;
import com.shop.inventory.infrastructure.InventoryRepository;
import com.shop.inventory.infrastructure.ReservationRepository;
import com.shop.tenant.application.TenantDirectory;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.data.domain.SliceImpl;

class InventoryJobsTest {

  private final TenantId shopA = new TenantId(UUID.randomUUID());
  private final TenantId shopB = new TenantId(UUID.randomUUID());
  private final TenantDirectory tenants = mock();
  private final ReservationRepository reservations = mock();
  private final StockReservationPort stock = mock();

  @BeforeEach
  void twoShops() {
    when(tenants.allIds()).thenReturn(List.of(shopA, shopB));
  }

  private ReservationExpiryJob job(Map<String, Object> beans) {
    var factory = new StaticListableBeanFactory(beans);
    return new ReservationExpiryJob(tenants, reservations, stock,
        factory.getBeanProvider(ReservationExpiryHandler.class), Clock.systemUTC());
  }

  @Test
  void oneFailingOrderDoesNotStopTheOthers() {
    when(reservations.findExpiredOrderIds(any(), any())).thenReturn(List.of(1L, 2L));
    doThrow(new IllegalStateException("busy")).when(stock).release(1L);
    job(Map.of()).releaseExpired();
    verify(stock, times(2)).release(2L); // once per shop
  }

  @Test
  void oneFailingShopDoesNotStopTheOthers() {
    when(reservations.findExpiredOrderIds(any(), any())).thenAnswer(call -> {
      if (TenantContext.require().equals(shopA)) {
        throw new IllegalStateException("down");
      }
      return List.of(5L);
    });
    job(Map.of()).releaseExpired();
    verify(stock).release(5L);
  }

  @Test
  void orderModuleTakesOverWhenPresent() {
    when(reservations.findExpiredOrderIds(any(), any())).thenReturn(List.of(1L));
    ReservationExpiryHandler orders = mock();
    job(Map.of("orders", orders)).releaseExpired();
    verify(orders, times(2)).expire(1L);
    verifyNoInteractions(stock);
  }

  @Test
  void reconcilerLoadsEveryShopEvenWhenOneFails() {
    InventoryRepository inventory = mock();
    when(inventory.findAllAvailability(any())).thenReturn(new SliceImpl<>(List.of(new Availability(7L, 4))));
    StockGateLoader gate = mock();
    doAnswer(call -> {
      assertThat(TenantContext.current()).isPresent();
      if (TenantContext.require().equals(shopA)) {
        throw new IllegalStateException("down");
      }
      return null;
    }).when(gate).load(any());
    assertThatCode(() -> new StockGateReconciler(tenants, inventory, gate).reconcile()).doesNotThrowAnyException();
    verify(gate, times(2)).load(eq(Map.of(7L, 4)));
  }
}
