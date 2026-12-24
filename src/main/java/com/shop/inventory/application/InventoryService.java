package com.shop.inventory.application;

import com.shop.common.event.EventPublisher;
import com.shop.common.event.StockStatusChangedEvent;
import com.shop.common.exception.NotFoundException;
import com.shop.common.util.Preconditions;
import com.shop.inventory.application.port.StockAdminPort;
import com.shop.inventory.application.port.StockQueryPort;
import com.shop.inventory.application.port.StockReservationPort;
import com.shop.inventory.application.port.StockStatus;
import com.shop.inventory.domain.Availability;
import com.shop.inventory.domain.Inventory;
import com.shop.inventory.domain.ReservationStatus;
import com.shop.inventory.domain.StockAdjustment;
import com.shop.inventory.domain.StockReservation;
import com.shop.inventory.infrastructure.InventoryRepository;
import com.shop.inventory.infrastructure.ReservationRepository;
import com.shop.inventory.infrastructure.StockAdjustmentRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.ObjIntConsumer;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The stock ledger. Every change happens under a row lock, so it is correct across all app instances. */
@Service
public class InventoryService implements StockReservationPort, StockQueryPort, StockAdminPort {

  private final InventoryRepository inventory;
  private final ReservationRepository reservations;
  private final StockAdjustmentRepository adjustments;
  private final StockGateLoader gate;
  private final EventPublisher events;
  private final Clock clock;
  private final Duration hold;

  InventoryService(InventoryRepository inventory, ReservationRepository reservations,
                   StockAdjustmentRepository adjustments, StockGateLoader gate, EventPublisher events, Clock clock,
                   @Value("${app.inventory.hold}") Duration hold) {
    this.inventory = inventory;
    this.reservations = reservations;
    this.adjustments = adjustments;
    this.gate = gate;
    this.events = events;
    this.clock = clock;
    this.hold = hold;
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED, timeout = 5)
  public void reserve(Long orderId, Map<Long, Integer> quantityByVariant) {
    Preconditions.check(!quantityByVariant.isEmpty(), "Nothing to reserve");
    List<Inventory> rows = lock(quantityByVariant.keySet());
    var before = statuses(rows);
    Instant expiry = clock.instant().plus(hold);
    for (Inventory row : rows) {
      int quantity = quantityByVariant.get(row.getVariantId());
      row.reserve(quantity); // throws: the whole transaction rolls back, nothing is partially held
      reservations.save(StockReservation.held(orderId, row.getVariantId(), quantity, expiry));
    }
    publishStatusChanges(rows, before);
  }

  @Override
  @Transactional
  public void release(Long orderId) {
    settle(orderId, ReservationStatus.HELD, Inventory::release, ReservationStatus.RELEASED);
  }

  @Override
  @Transactional
  public void commit(Long orderId) {
    settle(orderId, ReservationStatus.HELD, Inventory::commit, ReservationStatus.COMMITTED);
  }

  @Override
  @Transactional
  public void restock(Long orderId) {
    settle(orderId, ReservationStatus.COMMITTED, Inventory::adjust, ReservationStatus.RELEASED)
        .forEach(row -> loadGateAfterCommit(row.getVariantId(), row.getAvailable()));
  }

  @Override
  @Transactional
  public void create(Long productId, Long variantId, int initialStock) {
    inventory.save(Inventory.of(productId, variantId, initialStock));
    loadGateAfterCommit(variantId, initialStock);
  }

  @Override
  @Transactional
  public void retire(Long productId) {
    inventory.retire(productId);
  }

  @Override
  @Transactional(readOnly = true)
  public Map<Long, Integer> availableFor(Collection<Long> variantIds) {
    if (variantIds.isEmpty()) {
      return Map.of();
    }
    return inventory.findAvailability(variantIds).stream()
        .collect(Collectors.toMap(Availability::variantId, Availability::available));
  }

  @Transactional
  public Inventory adjust(Long variantId, int delta, String reason, String adjustedBy) {
    List<Inventory> rows = lock(List.of(variantId));
    Inventory row = rows.getFirst();
    if (row.isRetired()) {
      throw new NotFoundException("Variant", variantId);
    }
    var before = statuses(rows);
    row.adjust(delta);
    adjustments.save(StockAdjustment.of(row, delta, reason.trim(), adjustedBy));
    publishStatusChanges(rows, before);
    loadGateAfterCommit(variantId, row.getAvailable());
    return row;
  }

  private List<Inventory> settle(Long orderId, ReservationStatus from, ObjIntConsumer<Inventory> action,
                                 ReservationStatus target) {
    Map<Long, StockReservation> found = reservations.lockByOrder(orderId, from).stream()
        .collect(Collectors.toMap(StockReservation::getVariantId, Function.identity()));
    if (found.isEmpty()) {
      return List.of(); // already settled
    }
    List<Inventory> rows = lock(found.keySet());
    var before = statuses(rows);
    for (Inventory row : rows) {
      StockReservation reservation = found.get(row.getVariantId());
      action.accept(row, reservation.getQuantity());
      reservation.moveTo(target);
    }
    publishStatusChanges(rows, before);
    return rows;
  }

  private List<Inventory> lock(Collection<Long> variantIds) {
    var sorted = new TreeSet<>(variantIds);
    List<Inventory> rows = inventory.lockAllByVariantIds(sorted);
    if (rows.size() != sorted.size()) {
      rows.forEach(r -> sorted.remove(r.getVariantId()));
      throw new NotFoundException("Variant", sorted.first());
    }
    return rows;
  }

  private static Map<Long, StockStatus> statuses(List<Inventory> rows) {
    var result = new HashMap<Long, StockStatus>();
    rows.forEach(r -> result.put(r.getVariantId(), r.status()));
    return result;
  }

  private void publishStatusChanges(List<Inventory> rows, Map<Long, StockStatus> before) {
    var changed = rows.stream().filter(r -> r.status() != before.get(r.getVariantId())).toList();
    if (changed.isEmpty()) {
      return;
    }
    inventory.flush(); // so the event carries the new version
    changed.forEach(r -> events.publish(new StockStatusChangedEvent(
        r.getProductId(), r.getVariantId(), r.status().name(), r.getVersion())));
  }

  /** New and hand-counted stock reaches the gate at once instead of at the next reconciliation. */
  private void loadGateAfterCommit(Long variantId, int available) {
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override
      public void afterCommit() {
        gate.load(Map.of(variantId, available));
      }
    });
  }
}
