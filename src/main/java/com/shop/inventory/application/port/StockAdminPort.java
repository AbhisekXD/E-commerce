package com.shop.inventory.application.port;

/** Lets the catalog keep stock rows in step with its variants. */
public interface StockAdminPort {

  void create(Long productId, Long variantId, int initialStock);

  /** The product was removed: its stock is no longer listed or changed by hand, but open orders still settle. */
  void retire(Long productId);
}
