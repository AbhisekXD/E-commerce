package com.shop.inventory.application.port;

import java.util.Collection;
import java.util.Map;

public interface StockQueryPort {

  /** Units on sale per variant id. Variants without an inventory row are missing from the result. */
  Map<Long, Integer> availableFor(Collection<Long> variantIds);
}
