package com.shop.media.domain;

import java.util.List;

/** Naming of resized copies: {@code photo.jpg} becomes {@code photo-480.jpg} and so on. */
public final class Renditions {

  /** Longest side in pixels. */
  public static final List<Integer> SIZES = List.of(480, 960, 1600);
  public static final int LARGEST = 1600;

  private Renditions() {
    throw new AssertionError("utility class");
  }

  public static String key(String originalKey, int size) {
    int dot = originalKey.lastIndexOf('.');
    return originalKey.substring(0, dot) + "-" + size + originalKey.substring(dot);
  }

  public static List<String> allKeys(String originalKey) {
    return SIZES.stream().map(size -> key(originalKey, size)).toList();
  }
}
