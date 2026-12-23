package com.shop.common.util;

import com.shop.common.exception.BusinessException;
import com.shop.common.exception.NotFoundException;
import java.util.Optional;

public final class Preconditions {

  private Preconditions() {
    throw new AssertionError("utility class");
  }

  public static <T> T requireFound(Optional<T> found, String entity, Object id) {
    return found.orElseThrow(() -> new NotFoundException(entity, id));
  }

  public static void check(boolean condition, String message) {
    if (!condition) {
      throw new BusinessException(message);
    }
  }

  public static int requirePositive(int value, String name) {
    check(value > 0, name + " must be positive");
    return value;
  }
}
