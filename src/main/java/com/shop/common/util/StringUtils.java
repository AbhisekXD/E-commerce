package com.shop.common.util;

import java.util.Locale;

public final class StringUtils {

  private static final String MASK = "****";
  private static final int VISIBLE = 4;

  private StringUtils() {
    throw new AssertionError("utility class");
  }

  public static boolean isBlank(String s) {
    return s == null || s.isBlank();
  }

  public static String defaultIfBlank(String s, String fallback) {
    return isBlank(s) ? fallback : s;
  }

  public static String normalizeEmail(String email) {
    return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
  }

  /** Keeps the last four characters. A value of four or fewer is hidden completely. */
  public static String mask(String s) {
    return isBlank(s) || s.length() <= VISIBLE ? MASK : MASK + s.substring(s.length() - VISIBLE);
  }
}
