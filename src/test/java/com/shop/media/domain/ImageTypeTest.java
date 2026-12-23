package com.shop.media.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.support.TestImages;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ImageTypeTest {

  @Test
  void contentDecidesTheType() {
    assertThat(ImageType.sniff(TestImages.image("jpg", 2, 2))).contains(ImageType.JPEG);
    assertThat(ImageType.sniff(TestImages.image("png", 2, 2))).contains(ImageType.PNG);
    assertThat(ImageType.sniff("RIFF1234WEBPVP8 ".getBytes(StandardCharsets.US_ASCII))).contains(ImageType.WEBP);
    assertThat(ImageType.sniff("1234ftypavif".getBytes(StandardCharsets.US_ASCII))).contains(ImageType.AVIF);
    assertThat(ImageType.sniff("<svg onload=".getBytes(StandardCharsets.US_ASCII))).isEmpty();
    assertThat(ImageType.sniff(new byte[0])).isEmpty();
  }

  @Test
  void onlyListedTypesAreAllowed() {
    assertThat(ImageType.of("image/avif")).contains(ImageType.AVIF);
    assertThat(ImageType.of("image/svg+xml")).isEmpty();
    assertThat(ImageType.of(null)).isEmpty();
    assertThat(ImageType.WEBP.canBeResized()).isFalse();
  }

  @Test
  void resizedCopiesSitNextToTheOriginal() {
    assertThat(Renditions.allKeys("a/b.jpg")).containsExactly("a/b-480.jpg", "a/b-960.jpg", "a/b-1600.jpg");
  }
}
