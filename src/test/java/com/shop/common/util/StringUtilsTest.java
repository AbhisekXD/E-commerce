package com.shop.common.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class StringUtilsTest {

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "  ", "\t\n"})
  void blankUsesFallback(String s) {
    assertThat(StringUtils.isBlank(s)).isTrue();
    assertThat(StringUtils.defaultIfBlank(s, "f")).isEqualTo("f");
  }

  @Test
  void nonBlankIsKept() {
    assertThat(StringUtils.defaultIfBlank(" x ", "f")).isEqualTo(" x ");
  }

  @Test
  void normalizesEmailIndependentlyOfLocale() {
    Locale before = Locale.getDefault();
    try {
      Locale.setDefault(Locale.forLanguageTag("tr")); // Turkish lower-cases I to a dotless i
      assertThat(StringUtils.normalizeEmail("  INFO@Shop.IN ")).isEqualTo("info@shop.in");
    } finally {
      Locale.setDefault(before);
    }
    assertThat(StringUtils.normalizeEmail(null)).isNull();
  }

  @ParameterizedTest
  @CsvSource(value = {"NULL,****", "abc,****", "abcd,****", "4111111111111234,****1234"}, nullValues = "NULL")
  void masksAllButTheLastFour(String in, String out) {
    assertThat(StringUtils.mask(in)).isEqualTo(out);
  }
}
