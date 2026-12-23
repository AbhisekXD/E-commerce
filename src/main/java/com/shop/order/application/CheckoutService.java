package com.shop.order.application;

import com.shop.cart.application.port.CartCheckoutPort;
import com.shop.common.security.AuthPrincipal;
import com.shop.common.util.Preconditions;
import com.shop.inventory.application.port.StockGate;
import com.shop.inventory.domain.InsufficientStockException;
import com.shop.order.domain.Order;
import com.shop.order.domain.ShippingAddress;
import java.util.Optional;
import java.util.SortedMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Checkout facade. The stock gate is asked before any row is locked, so a sold-out sale never queues
 * on the database. Not transactional itself: the gate must be told when the transaction fails.
 */
@Service
@RequiredArgsConstructor
public class CheckoutService {

  private final CheckoutTransaction transaction;
  private final CartCheckoutPort cart;
  private final StockGate gate;

  /** The same key always returns the same order. */
  public OrderResponse checkout(Long customerId, AuthPrincipal buyer, String idempotencyKey, ShippingAddress address) {
    Optional<OrderResponse> earlier = transaction.find(customerId, idempotencyKey);
    if (earlier.isPresent()) {
      return earlier.get();
    }
    SortedMap<Long, Integer> wanted = cart.quantities(customerId);
    if (wanted.isEmpty()) { // or a parallel request with this key has just emptied it
      Optional<OrderResponse> parallel = transaction.find(customerId, idempotencyKey);
      Preconditions.check(parallel.isPresent(), "The cart is empty");
      return parallel.get();
    }

    String gateKey = Order.gateKey(customerId, idempotencyKey);
    StockGate.Result result = gate.tryAcquire(gateKey, wanted);
    if (result == StockGate.Result.SOLD_OUT) {
      throw new InsufficientStockException(wanted.keySet());
    }
    try {
      return transaction.place(customerId, buyer, idempotencyKey, address, wanted);
    } catch (RuntimeException e) {
      Optional<OrderResponse> parallel = transaction.find(customerId, idempotencyKey);
      if (parallel.isPresent()) { // the gate tokens belong to that order, so they must not go back
        return parallel.get();
      }
      if (result == StockGate.Result.ACQUIRED) {
        gate.release(gateKey);
      }
      throw e;
    }
  }
}
