package com.shop.catalog.application.port;

/** What the media module needs from the catalog. */
public interface ProductImagePort {

  /** Fails unless the product exists and, when given, the option value belongs to it. */
  void requireProduct(Long productId, Long optionValueId);

  /** Raises the product's version and announces its new state. Joins the caller's transaction. */
  void productChanged(Long productId);
}
