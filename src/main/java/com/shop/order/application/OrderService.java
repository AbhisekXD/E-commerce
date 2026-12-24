package com.shop.order.application;

import com.shop.common.exception.NotFoundException;
import com.shop.common.response.PageResponse;
import com.shop.common.util.PageUtils;
import com.shop.common.util.Preconditions;
import com.shop.inventory.application.port.ReservationExpiryHandler;
import com.shop.order.application.port.OrderPaymentPort;
import com.shop.order.domain.Order;
import com.shop.order.domain.OrderStatus;
import com.shop.order.infrastructure.OrderRepository;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderService implements OrderPaymentPort, ReservationExpiryHandler {

  private static final String ORDER = "Order";
  private static final Instant END_OF_TIME = Instant.parse("9999-12-31T00:00:00Z");
  /** PAID comes only from a payment and EXPIRED only from the clock. */
  private static final Set<OrderStatus> SET_BY_SELLER =
      Set.of(OrderStatus.SHIPPED, OrderStatus.DELIVERED, OrderStatus.CANCELLED, OrderStatus.REFUNDED);

  private final OrderRepository orders;
  private final OrderTransitions transitions;

  /** Newest first. Pass createdAt and id of the last order seen to get the next ones. */
  @Transactional(readOnly = true)
  public List<OrderResponse> history(Long customerId, Instant before, Long beforeId, int limit) {
    return orders.history(customerId, before == null ? END_OF_TIME : before,
            beforeId == null ? Long.MAX_VALUE : beforeId, Limit.of(Math.clamp(limit, 1, PageUtils.MAX_PAGE_SIZE)))
        .stream().map(OrderResponse::forBuyer).toList();
  }

  @Transactional(readOnly = true)
  public OrderResponse forCustomer(Long customerId, Long orderId) {
    return OrderResponse.forBuyer(
        Preconditions.requireFound(orders.findByIdAndCustomerId(orderId, customerId), ORDER, orderId));
  }

  @Transactional
  public OrderResponse cancel(Long customerId, Long orderId) {
    Order order = locked(orderId);
    if (!order.getCustomerId().equals(customerId)) {
      throw new NotFoundException(ORDER, orderId);
    }
    Preconditions.check(order.getStatus() == OrderStatus.PENDING_PAYMENT, "Only an unpaid order can be cancelled");
    transitions.apply(order, OrderStatus.CANCELLED);
    return OrderResponse.forBuyer(order);
  }

  @Transactional(readOnly = true)
  public PageResponse<OrderResponse> forSeller(OrderStatus status, int page, int size) {
    var request = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, PageUtils.MAX_PAGE_SIZE));
    var found = status == null
        ? orders.findAllByOrderByCreatedAtDescIdDesc(request)
        : orders.findByStatusOrderByCreatedAtDescIdDesc(status, request);
    return PageResponse.from(found.map(OrderResponse::forSeller));
  }

  @Transactional(readOnly = true)
  public OrderResponse forSeller(Long orderId) {
    return OrderResponse.forSeller(Preconditions.requireFound(orders.findById(orderId), ORDER, orderId));
  }

  /** {@code restock} matters only for goods that were delivered: the seller says whether they came back fit for sale. */
  @Transactional
  public OrderResponse changeStatus(Long orderId, OrderStatus target, boolean restock) {
    Preconditions.check(SET_BY_SELLER.contains(target), "The status %s cannot be set by hand".formatted(target));
    Order order = locked(orderId);
    transitions.apply(order, target, restock);
    return OrderResponse.forSeller(order);
  }

  /** Called by the inventory job when a reservation ran out. Does nothing if the order was paid or closed meanwhile. */
  @Override
  @Transactional
  public void expire(Long orderId) {
    Order order = locked(orderId);
    if (order.getStatus() == OrderStatus.PENDING_PAYMENT) {
      transitions.apply(order, OrderStatus.EXPIRED);
    }
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public PayableOrder lock(Long orderId) {
    Order o = locked(orderId);
    return new PayableOrder(o.getId(), o.getCustomerId(), o.getStatus() == OrderStatus.PENDING_PAYMENT, o.getTotal(),
        o.getCurrency());
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void confirm(Long orderId, String paymentMethod) {
    Order order = locked(orderId);
    order.paidWith(paymentMethod);
    transitions.apply(order, OrderStatus.PAID);
  }

  private Order locked(Long orderId) {
    return Preconditions.requireFound(orders.lockById(orderId), ORDER, orderId);
  }
}
