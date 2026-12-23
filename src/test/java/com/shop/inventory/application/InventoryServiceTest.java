package com.shop.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shop.common.event.EventPublisher;
import com.shop.common.event.StockStatusChangedEvent;
import com.shop.common.exception.BusinessException;
import com.shop.common.exception.NotFoundException;
import com.shop.inventory.domain.Inventory;
import com.shop.inventory.domain.ReservationStatus;
import com.shop.inventory.domain.StockReservation;
import com.shop.inventory.infrastructure.InventoryRepository;
import com.shop.inventory.infrastructure.ReservationRepository;
import com.shop.inventory.infrastructure.StockAdjustmentRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class InventoryServiceTest {

  private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

  private final InventoryRepository inventory = mock();
  private final ReservationRepository reservations = mock();
  private final EventPublisher events = mock();
  private final InventoryService service = new InventoryService(inventory, reservations,
      mock(StockAdjustmentRepository.class), mock(StockGateLoader.class), events, Clock.fixed(NOW, ZoneOffset.UTC),
      Duration.ofMinutes(15));
  private final Inventory row = Inventory.of(1L, 7L, 6);

  @BeforeEach
  void oneVariant() {
    ReflectionTestUtils.setField(row, "version", 3L);
    when(inventory.lockAllByVariantIds(any())).thenReturn(List.of(row));
  }

  @Test
  void heldStockExpiresAndLowStockIsAnnounced() {
    service.reserve(9L, Map.of(7L, 2));

    var saved = ArgumentCaptor.forClass(StockReservation.class);
    verify(reservations).save(saved.capture());
    assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plusSeconds(900));
    verify(events).publish(new StockStatusChangedEvent(1L, 7L, "LOW_STOCK", 3));
  }

  @Test
  void unchangedStatusIsNotAnnounced() {
    row.adjust(10);
    service.reserve(9L, Map.of(7L, 2));
    verifyNoInteractions(events);
  }

  @Test
  void settlingAnOrderWithoutHeldStockDoesNothing() {
    when(reservations.lockByOrder(9L, ReservationStatus.HELD)).thenReturn(List.of());
    service.release(9L);
    service.commit(9L);
    verifyNoInteractions(inventory, events);
  }

  @Test
  void unknownVariantIsNamed() {
    assertThatThrownBy(() -> service.reserve(9L, Map.of(7L, 1, 8L, 1)))
        .isInstanceOf(NotFoundException.class).hasMessage("Variant 8 not found");
    assertThatThrownBy(() -> service.reserve(9L, Map.of())).isInstanceOf(BusinessException.class);
    assertThat(service.availableFor(Set.of())).isEmpty();
  }
}
