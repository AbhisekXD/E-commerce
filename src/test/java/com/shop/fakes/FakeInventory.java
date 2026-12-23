package com.shop.fakes;

import com.shop.cart.application.port.OutOfStockException;
import com.shop.inventory.application.port.StockAdminPort;
import com.shop.inventory.application.port.StockGate;
import com.shop.inventory.application.port.StockQueryPort;
import com.shop.inventory.application.port.StockReservationPort;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** TEMPORARY, see package-info. In memory; a rolled-back transaction gives its units back. */
@Component
class FakeInventory implements StockReservationPort, StockQueryPort, StockAdminPort, StockGate {

  private final Map<Long, Integer> available = new ConcurrentHashMap<>();
  private final Map<Long, Map<Long, Integer>> held = new ConcurrentHashMap<>();

  @Override
  public void create(Long productId, Long variantId, int initialStock) {
    available.put(variantId, initialStock);
  }

  @Override
  public Map<Long, Integer> availableFor(Collection<Long> variantIds) {
    var result = new HashMap<Long, Integer>();
    variantIds.stream().filter(available::containsKey).forEach(id -> result.put(id, available.get(id)));
    return result;
  }

  @Override
  public void reserve(Long orderId, Map<Long, Integer> quantityByVariant) {
    var taken = new TreeMap<Long, Integer>();
    held.put(orderId, taken);
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override
      public void afterCompletion(int status) {
        if (status != STATUS_COMMITTED) {
          release(orderId);
        }
      }
    });
    quantityByVariant.forEach((id, wanted) -> {
      available.compute(id, (k, left) -> {
        if (left == null || left < wanted) {
          throw new OutOfStockException(id, wanted, left == null ? 0 : left);
        }
        return left - wanted;
      });
      taken.put(id, wanted);
    });
  }

  @Override
  public void release(Long orderId) {
    var taken = held.remove(orderId);
    if (taken != null) {
      taken.forEach((id, quantity) -> available.merge(id, quantity, Integer::sum));
    }
  }

  @Override
  public void commit(Long orderId) {
    held.remove(orderId);
  }

  @Override
  public Result tryAcquire(String gateKey, Map<Long, Integer> quantityByVariant) {
    return Result.UNAVAILABLE; // the documented fallback: go straight to the database path
  }

  @Override
  public void release(String gateKey) {
    // nothing was acquired
  }
}
