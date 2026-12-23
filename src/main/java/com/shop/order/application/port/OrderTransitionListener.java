package com.shop.order.application.port;

import com.shop.order.domain.OrderStatus;

/** Lets another module change its own data in the same transaction as the order. Never call the network here. */
public interface OrderTransitionListener {

  void onTransition(Long orderId, OrderStatus newStatus);
}
