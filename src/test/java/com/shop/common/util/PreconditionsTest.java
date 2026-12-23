package com.shop.common.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNoException;

import com.shop.common.exception.BusinessException;
import com.shop.common.exception.NotFoundException;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PreconditionsTest {

  @Test
  void requireFoundUnwrapsOrThrows() {
    assertThat(Preconditions.requireFound(Optional.of("x"), "Product", 1)).isEqualTo("x");
    assertThatExceptionOfType(NotFoundException.class)
        .isThrownBy(() -> Preconditions.requireFound(Optional.empty(), "Product", 1))
        .withMessage("Product 1 not found");
  }

  @Test
  void checkThrowsOnlyWhenFalse() {
    assertThatNoException().isThrownBy(() -> Preconditions.check(true, "no"));
    assertThatExceptionOfType(BusinessException.class)
        .isThrownBy(() -> Preconditions.check(false, "Cart is empty")).withMessage("Cart is empty");
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
  void requirePositiveRejects(int value) {
    assertThatExceptionOfType(BusinessException.class)
        .isThrownBy(() -> Preconditions.requirePositive(value, "quantity"))
        .withMessage("quantity must be positive");
  }

  @Test
  void requirePositiveReturnsTheValue() {
    assertThat(Preconditions.requirePositive(3, "quantity")).isEqualTo(3);
  }
}
