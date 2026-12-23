package com.shop.inventory.domain;

import com.shop.common.exception.BusinessException;
import com.shop.common.exception.ErrorCode;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public class InsufficientStockException extends BusinessException {

  public InsufficientStockException(Long variantId, int wanted, int left) {
    super(ErrorCode.INSUFFICIENT_STOCK, left == 0 ? "Sold out" : "Only %d left".formatted(left),
        Map.of("variantId", variantId, "wanted", wanted, "available", left));
  }

  public InsufficientStockException(Collection<Long> variantIds) {
    super(ErrorCode.INSUFFICIENT_STOCK, "Some items are sold out", Map.of("variantIds", List.copyOf(variantIds)));
  }
}
