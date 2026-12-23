package com.shop.media.infrastructure;

import com.shop.media.application.ImageResizer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import net.coobird.thumbnailator.Thumbnails;
import org.springframework.stereotype.Component;

/** Keeps the format, turns photos upright as their EXIF data says, and writes no metadata. */
@Component
class ThumbnailatorResizer implements ImageResizer {

  /** A small file can unpack to gigabytes, so the size is read from the header before decoding. */
  private static final long MAX_PIXELS = 40_000_000L;
  private static final double QUALITY = 0.82;

  @Override
  public byte[] resize(byte[] original, int longestSide) {
    try {
      int side = Math.min(longestSide, longestSideOf(original));
      var out = new ByteArrayOutputStream();
      Thumbnails.of(new ByteArrayInputStream(original)).size(side, side).outputQuality(QUALITY).toOutputStream(out);
      return out.toByteArray();
    } catch (IOException e) {
      throw new IllegalArgumentException("Unreadable image", e);
    }
  }

  private static int longestSideOf(byte[] image) throws IOException {
    try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(image))) {
      var readers = ImageIO.getImageReaders(in);
      if (!readers.hasNext()) {
        throw new IllegalArgumentException("Not an image");
      }
      ImageReader reader = readers.next();
      try {
        reader.setInput(in);
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        if ((long) width * height > MAX_PIXELS) {
          throw new IllegalArgumentException("Image has too many pixels: %d x %d".formatted(width, height));
        }
        return Math.max(width, height);
      } finally {
        reader.dispose();
      }
    }
  }
}
