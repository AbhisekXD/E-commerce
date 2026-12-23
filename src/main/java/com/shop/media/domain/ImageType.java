package com.shop.media.domain;

import java.util.Arrays;
import java.util.Optional;

/** The image formats sellers may upload. */
public enum ImageType {
  JPEG("image/jpeg", "jpg"),
  PNG("image/png", "png"),
  WEBP("image/webp", "webp"),
  AVIF("image/avif", "avif");

  /** How many leading bytes {@link #sniff} needs. */
  public static final int HEADER_BYTES = 12;

  private final String contentType;
  private final String extension;

  ImageType(String contentType, String extension) {
    this.contentType = contentType;
    this.extension = extension;
  }

  public String contentType() {
    return contentType;
  }

  public String extension() {
    return extension;
  }

  /** WebP and AVIF are already small, and Java cannot read them. */
  public boolean canBeResized() {
    return this == JPEG || this == PNG;
  }

  public static Optional<ImageType> of(String contentType) {
    return Arrays.stream(values()).filter(t -> t.contentType.equalsIgnoreCase(contentType)).findFirst();
  }

  /** Looks at the file itself, because the declared type is only what the browser claimed. */
  public static Optional<ImageType> sniff(byte[] header) {
    if (startsWith(header, 0, 0xFF, 0xD8, 0xFF)) {
      return Optional.of(JPEG);
    }
    if (startsWith(header, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
      return Optional.of(PNG);
    }
    if (startsWith(header, 0, 'R', 'I', 'F', 'F') && startsWith(header, 8, 'W', 'E', 'B', 'P')) {
      return Optional.of(WEBP);
    }
    if (startsWith(header, 4, 'f', 't', 'y', 'p', 'a', 'v', 'i')) {
      return Optional.of(AVIF);
    }
    return Optional.empty();
  }

  private static boolean startsWith(byte[] data, int offset, int... expected) {
    if (data.length < offset + expected.length) {
      return false;
    }
    for (int i = 0; i < expected.length; i++) {
      if ((data[offset + i] & 0xFF) != expected[i]) {
        return false;
      }
    }
    return true;
  }
}
