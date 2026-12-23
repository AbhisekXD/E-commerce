package com.shop.inventory.application.port;

/** Lets the catalog create stock rows together with new variants. */
public interface StockAdminPort {

  void create(Long productId, Long variantId, int initialStock);
}
