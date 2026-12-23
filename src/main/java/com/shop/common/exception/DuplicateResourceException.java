package com.shop.common.exception;

import java.util.Map;
import java.util.Objects;

public class DuplicateResourceException extends AppException {

  public DuplicateResourceException(String field, Object value) {
    super(
        ErrorCode.DUPLICATE_RESOURCE,
        "%s already exists".formatted(field),
        Map.of(field, Objects.requireNonNullElse(value, "null")));
  }
}
