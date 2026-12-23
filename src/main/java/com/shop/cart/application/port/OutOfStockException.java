package com.shop.cart.application.port;

import com.shop.common.exception.BusinessException;
import com.shop.common.exception.ErrorCode;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Detected before any row is locked: in the cart, or by the stock gate. */
public class OutOfStockException extends BusinessException {

  public OutOfStockException(Long variantId, int wanted, int left) {
    super(ErrorCode.INSUFFICIENT_STOCK, "Only %d left".formatted(left),
        Map.of("variantId", variantId, "wanted", wanted, "available", left));
  }

  public OutOfStockException(Collection<Long> variantIds) {
    super(ErrorCode.INSUFFICIENT_STOCK, "Some items are sold out", Map.of("variantIds", List.copyOf(variantIds)));
  }
}
