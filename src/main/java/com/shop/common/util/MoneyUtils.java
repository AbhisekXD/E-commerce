package com.shop.common.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;

public final class MoneyUtils {

  public static final String DEFAULT_CURRENCY = "INR";
  private static final int SCALE = 2;

  private MoneyUtils() {
    throw new AssertionError("utility class");
  }

  public static BigDecimal normalize(BigDecimal value) {
    return value.setScale(SCALE, RoundingMode.HALF_EVEN);
  }

  public static BigDecimal multiply(BigDecimal price, int quantity) {
    return normalize(price.multiply(BigDecimal.valueOf(quantity)));
  }

  public static BigDecimal sum(Collection<BigDecimal> values) {
    return normalize(values.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
  }

  /** Paise. The only path for amounts sent to payment gateways. */
  public static long toMinorUnits(BigDecimal value) {
    return normalize(value).movePointRight(SCALE).longValueExact();
  }
}
