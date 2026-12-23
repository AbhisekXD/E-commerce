package com.shop.common.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MoneyUtilsTest {

  @ParameterizedTest
  @CsvSource({"1,1.00", "2.345,2.34", "2.355,2.36", "2.3451,2.35", "-2.345,-2.34"})
  void normalizeUsesBankersRounding(String in, String out) {
    assertThat(MoneyUtils.normalize(new BigDecimal(in))).isEqualTo(new BigDecimal(out));
  }

  @Test
  void multiplies() {
    assertThat(MoneyUtils.multiply(new BigDecimal("499.99"), 3)).isEqualTo(new BigDecimal("1499.97"));
    assertThat(MoneyUtils.multiply(new BigDecimal("499.99"), 0)).isEqualTo(new BigDecimal("0.00"));
  }

  @Test
  void sumsExactly() {
    assertThat(MoneyUtils.sum(List.of(new BigDecimal("0.10"), new BigDecimal("0.20"))))
        .isEqualTo(new BigDecimal("0.30"));
    assertThat(MoneyUtils.sum(List.of())).isEqualTo(new BigDecimal("0.00"));
  }

  @ParameterizedTest
  @CsvSource({"499,49900", "0.01,1", "1048.50,104850", "0,0", "9999999999.99,999999999999"})
  void convertsToPaise(String in, long out) {
    assertThat(MoneyUtils.toMinorUnits(new BigDecimal(in))).isEqualTo(out);
  }

  @Test
  void overflowFailsInsteadOfWrapping() {
    var huge = new BigDecimal("1e18");
    assertThatExceptionOfType(ArithmeticException.class).isThrownBy(() -> MoneyUtils.toMinorUnits(huge));
  }
}
