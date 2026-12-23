package com.shop.order.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shop.cart.application.port.CartCheckoutPort;
import com.shop.common.exception.ConflictException;
import com.shop.inventory.application.port.StockGate;
import com.shop.inventory.application.port.StockGate.Result;
import com.shop.inventory.domain.InsufficientStockException;
import com.shop.order.domain.OrderStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** How checkout treats the stock gate; the database part is covered by OrderIT. */
class CheckoutServiceTest {

  private static final SortedMap<Long, Integer> CART = new TreeMap<>(Map.of(5L, 2));
  private static final OrderResponse ORDER = new OrderResponse(
      1L, OrderStatus.PENDING_PAYMENT, null, BigDecimal.TEN, "INR", List.of(), null, null, null);

  private final CheckoutTransaction transaction = mock();
  private final CartCheckoutPort cart = mock();
  private final StockGate gate = mock();
  private final CheckoutService checkout = new CheckoutService(transaction, cart, gate);

  @BeforeEach
  void cartWithOneItem() {
    when(cart.quantities(7L)).thenReturn(CART);
    when(transaction.find(7L, "k")).thenReturn(Optional.empty());
  }

  private OrderResponse place() {
    return checkout.checkout(7L, null, "k", null);
  }

  private void placingFails() {
    when(transaction.place(any(), any(), any(), any(), any())).thenThrow(new ConflictException("changed"));
  }

  @Test
  void aKnownKeyNeedsNoStock() {
    when(transaction.find(7L, "k")).thenReturn(Optional.of(ORDER));
    assertThat(place()).isSameAs(ORDER);
    verifyNoInteractions(gate, cart);
  }

  @Test
  void aSoldOutSaleNeverReachesTheDatabase() {
    when(gate.tryAcquire("7:k", CART)).thenReturn(Result.SOLD_OUT);
    assertThatThrownBy(this::place).isInstanceOf(InsufficientStockException.class);
    verify(transaction, never()).place(any(), any(), any(), any(), any());
  }

  @ParameterizedTest
  @EnumSource(value = Result.class, names = {"ACQUIRED", "UNAVAILABLE"})
  void aMissingGateDoesNotStopSales(Result result) {
    when(gate.tryAcquire("7:k", CART)).thenReturn(result);
    when(transaction.place(7L, null, "k", null, CART)).thenReturn(ORDER);
    assertThat(place()).isSameAs(ORDER);
    verify(gate, never()).release(any());
  }

  @Test
  void tokensGoBackWhenTheTransactionFails() {
    when(gate.tryAcquire("7:k", CART)).thenReturn(Result.ACQUIRED);
    placingFails();
    assertThatThrownBy(this::place).isInstanceOf(ConflictException.class);
    verify(gate).release("7:k");
  }

  @Test
  void tokensStayWhenAParallelRequestPlacedTheOrder() {
    when(gate.tryAcquire("7:k", CART)).thenReturn(Result.ACQUIRED);
    placingFails();
    when(transaction.find(7L, "k")).thenReturn(Optional.empty(), Optional.of(ORDER));
    assertThat(place()).isSameAs(ORDER);
    verify(gate, never()).release(any());
  }

  @Test
  void anEmptiedCartMayMeanTheOrderExists() {
    when(cart.quantities(7L)).thenReturn(new TreeMap<>());
    when(transaction.find(7L, "k")).thenReturn(Optional.empty(), Optional.of(ORDER));
    assertThat(place()).isSameAs(ORDER);
  }
}
