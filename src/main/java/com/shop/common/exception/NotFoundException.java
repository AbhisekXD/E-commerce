package com.shop.common.exception;

import java.util.Map;
import java.util.Objects;

public class NotFoundException extends AppException {

  public NotFoundException(String entity, Object id) {
    super(
        ErrorCode.RESOURCE_NOT_FOUND,
        "%s %s not found".formatted(entity, id),
        Map.of("entity", entity, "id", Objects.requireNonNullElse(id, "null")));
  }
}
