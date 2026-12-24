package com.shop.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.common.exception.BusinessException;
import com.shop.common.exception.ErrorCode;
import com.shop.inventory.application.port.StockStatus;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class InventoryTest {

  private static Inventory withAvailable(int available) {
    return Inventory.of(1L, 7L, available);
  }

  private static void assertStock(Inventory row, int available, int reserved) {
    assertThat(row.getAvailable()).isEqualTo(available);
    assertThat(row.getReserved()).isEqualTo(reserved);
  }

  @Test
  void reservedStockIsEitherReleasedOrCommitted() {
    var row = withAvailable(10);
    row.reserve(5);
    assertStock(row, 5, 5);
    row.release(2);
    assertStock(row, 7, 3);
    row.commit(3);
    assertStock(row, 7, 0);
  }

  @Test
  void cannotReserveMoreThanAvailable() {
    var row = withAvailable(2);
    assertThatThrownBy(() -> row.reserve(3)).isInstanceOfSatisfying(InsufficientStockException.class, e -> {
      assertThat(e.getCode()).isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
      assertThat(e.getDetails()).containsEntry("variantId", 7L).containsEntry("wanted", 3).containsEntry("available", 2);
    });
    assertStock(row, 2, 0);
    assertThatThrownBy(() -> withAvailable(0).reserve(1)).hasMessage("Sold out");
    assertThatThrownBy(() -> row.reserve(0)).isInstanceOf(BusinessException.class);
  }

  @Test
  void cannotSettleMoreThanWasReserved() {
    var row = withAvailable(2);
    row.reserve(1);
    assertThatThrownBy(() -> row.release(2)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> row.commit(0)).isInstanceOf(IllegalStateException.class);
    assertStock(row, 1, 1);
  }

  @Test
  void manualChangesKeepStockWithinBounds() {
    var row = withAvailable(5);
    row.adjust(-5);
    assertStock(row, 0, 0);
    assertThatThrownBy(() -> row.adjust(-1)).isInstanceOf(BusinessException.class).hasMessage("Only 0 in stock");
    assertThatThrownBy(() -> row.adjust(0)).isInstanceOf(BusinessException.class);
    row.adjust(Integer.MAX_VALUE);
    assertThatThrownBy(() -> row.adjust(1)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> withAvailable(-1)).isInstanceOf(BusinessException.class);
  }

  @ParameterizedTest
  @CsvSource({"-1,OUT_OF_STOCK", "0,OUT_OF_STOCK", "1,LOW_STOCK", "5,LOW_STOCK", "6,IN_STOCK"})
  void statusHidesTheExactCount(int available, StockStatus expected) {
    assertThat(StockStatus.of(available)).isEqualTo(expected);
  }

  @Test
  void reservationIsSettledOnceAndComesBackOnce() {
    var reservation = StockReservation.held(1L, 7L, 2, Instant.EPOCH);
    reservation.moveTo(ReservationStatus.COMMITTED);
    assertThatThrownBy(() -> reservation.moveTo(ReservationStatus.COMMITTED)).isInstanceOf(IllegalStateException.class);
    reservation.moveTo(ReservationStatus.RELEASED);
    assertThatThrownBy(() -> reservation.moveTo(ReservationStatus.RELEASED)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void soldOutBasketNamesItsVariants() {
    assertThat(new InsufficientStockException(List.of(1L, 2L)).getDetails()).containsEntry("variantIds", List.of(1L, 2L));
  }
}
