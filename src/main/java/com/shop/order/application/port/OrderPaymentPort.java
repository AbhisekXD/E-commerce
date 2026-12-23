package com.shop.order.application.port;

import java.math.BigDecimal;

/** What the payment module may do with an order. All methods join the caller's transaction. */
public interface OrderPaymentPort {

  record PayableOrder(Long id, Long customerId, boolean awaitingPayment, BigDecimal total, String currency) {}

  /** Locks the order row until the transaction ends. */
  PayableOrder lock(Long orderId);

  /** The order is confirmed. For cash on delivery the money follows later. */
  void confirm(Long orderId, String paymentMethod);

  void paymentFailed(Long orderId);
}
