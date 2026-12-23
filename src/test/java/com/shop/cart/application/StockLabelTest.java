package com.shop.cart.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class StockLabelTest {

  @ParameterizedTest
  @CsvSource({"-1, OUT_OF_STOCK", "0, OUT_OF_STOCK", "1, LOW_STOCK", "5, LOW_STOCK", "6, IN_STOCK"})
  void levels(int available, String expected) {
    assertThat(StockLabel.of(available)).isEqualTo(expected);
  }
}
