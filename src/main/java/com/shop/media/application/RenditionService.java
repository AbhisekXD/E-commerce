package com.shop.media.application;

import com.shop.catalog.application.port.ProductImagePort;
import com.shop.media.application.port.RenditionPort;
import com.shop.media.domain.ImageType;
import com.shop.media.domain.Media;
import com.shop.media.domain.Renditions;
import com.shop.media.infrastructure.MediaRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Slf4j
class RenditionService implements RenditionPort {

  private final MediaRepository media;
  private final ObjectStorage storage;
  private final ImageResizer resizer;
  private final ProductImagePort products;
  private final TransactionTemplate tx;

  RenditionService(MediaRepository media, ObjectStorage storage, ImageResizer resizer, ProductImagePort products,
                   PlatformTransactionManager txManager) {
    this.media = media;
    this.storage = storage;
    this.resizer = resizer;
    this.products = products;
    this.tx = new TransactionTemplate(txManager);
  }

  /** No transaction is open while the image is downloaded, resized and stored. */
  @Override
  public void createFor(Long mediaId) {
    Media image = media.findById(mediaId).orElse(null);
    if (image == null || image.isRenditionsReady() || !resizable(image)) {
      return;
    }
    try {
      byte[] original = storage.read(image.getObjectKey());
      for (int size : Renditions.SIZES) {
        storage.write(Renditions.key(image.getObjectKey(), size), image.getContentType(),
            resizer.resize(original, size));
      }
    } catch (IllegalArgumentException e) {
      log.warn("Image {} cannot be resized, the original stays in use: {}", mediaId, e.getMessage());
      return;
    }
    tx.executeWithoutResult(s -> {
      if (media.markRenditionsReady(mediaId) == 1) {
        products.productChanged(image.getProductId());
      }
    });
  }

  private static boolean resizable(Media image) {
    return ImageType.of(image.getContentType()).filter(ImageType::canBeResized).isPresent();
  }
}
