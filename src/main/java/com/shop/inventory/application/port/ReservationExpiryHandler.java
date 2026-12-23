package com.shop.inventory.application.port;

/**
 * Implemented by the order module: moves the order to EXPIRED and releases its stock in one
 * transaction. Without an implementation the inventory job only releases the stock.
 */
public interface ReservationExpiryHandler {

  void expire(Long orderId);
}
