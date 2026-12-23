package com.shop.media.application;

/** Makes a smaller copy without camera data such as the place where a photo was taken. */
public interface ImageResizer {

  /** Never enlarges. Throws IllegalArgumentException when the content is not a usable image. */
  byte[] resize(byte[] original, int longestSide);
}
