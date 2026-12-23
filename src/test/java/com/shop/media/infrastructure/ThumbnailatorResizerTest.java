package com.shop.media.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.media.domain.ImageType;
import com.shop.support.TestImages;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ThumbnailatorResizerTest {

  private final ThumbnailatorResizer resizer = new ThumbnailatorResizer();

  private static List<Integer> size(byte[] image) throws IOException {
    BufferedImage read = ImageIO.read(new ByteArrayInputStream(image));
    return List.of(read.getWidth(), read.getHeight());
  }

  @Test
  void shrinksToTheLongestSideAndKeepsTheFormat() throws IOException {
    byte[] small = resizer.resize(TestImages.image("png", 1000, 500), 480);
    assertThat(size(small)).containsExactly(480, 240);
    assertThat(ImageType.sniff(small)).contains(ImageType.PNG);
  }

  @Test
  void neverEnlarges() throws IOException {
    assertThat(size(resizer.resize(TestImages.image("jpg", 100, 50), 480))).containsExactly(100, 50);
  }

  @Test
  void hugeOrBrokenFilesAreRefused() {
    byte[] bomb = TestImages.image("png", 1, 1);
    ByteBuffer.wrap(bomb).putInt(16, 50_000).putInt(20, 50_000); // width and height in the PNG header
    assertThatThrownBy(() -> resizer.resize(bomb, 480)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> resizer.resize(new byte[] {1, 2, 3}, 480)).isInstanceOf(IllegalArgumentException.class);
  }
}
