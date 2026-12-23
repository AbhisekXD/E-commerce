package com.shop.media.application;

import com.shop.catalog.application.port.ProductImagePort;
import com.shop.common.event.EventPublisher;
import com.shop.common.event.MediaUploadedEvent;
import com.shop.common.exception.NotFoundException;
import com.shop.common.tenant.TenantContext;
import com.shop.common.util.Preconditions;
import com.shop.media.application.ObjectStorage.ObjectInfo;
import com.shop.media.application.ObjectStorage.PresignedUpload;
import com.shop.media.domain.ImageType;
import com.shop.media.domain.Media;
import com.shop.media.domain.Renditions;
import com.shop.media.infrastructure.MediaRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Image uploads. The browser talks to object storage directly; the API only signs and checks. */
@Service
@Slf4j
public class MediaService {

  public record UploadTicket(String url, Map<String, String> headers, String key) {}

  public record MediaView(Long id, String url) {}

  static final long MAX_BYTES = 10L * 1024 * 1024;
  private static final Duration UPLOAD_TTL = Duration.ofMinutes(5);

  private final ObjectStorage storage;
  private final MediaRepository media;
  private final ProductImagePort products;
  private final EventPublisher events;
  private final TransactionTemplate tx;

  MediaService(ObjectStorage storage, MediaRepository media, ProductImagePort products, EventPublisher events,
               PlatformTransactionManager txManager) {
    this.storage = storage;
    this.media = media;
    this.products = products;
    this.events = events;
    this.tx = new TransactionTemplate(txManager);
  }

  public UploadTicket uploadUrl(Long productId, String contentType, long size) {
    ImageType type = requireImage(contentType);
    requireSize(size);
    products.requireProduct(productId, null);
    String key = prefix(productId) + UUID.randomUUID() + "." + type.extension();
    PresignedUpload signed = storage.presignUpload(key, type.contentType(), size, UPLOAD_TTL);
    return new UploadTicket(signed.url(), signed.headers(), key);
  }

  /** Storage is asked before the transaction starts, so no database connection waits for it. */
  public MediaView confirm(Long productId, String key, Long optionValueId) {
    Preconditions.check(key.startsWith(prefix(productId)), "This upload belongs to another product");
    ObjectInfo info = storage.stat(key).orElseThrow(() -> new NotFoundException("Upload", key));
    requireSize(info.size());
    ImageType type = requireImage(info.contentType());
    Preconditions.check(ImageType.sniff(storage.readStart(key, ImageType.HEADER_BYTES)).equals(Optional.of(type)),
        "The file is not a valid image");
    Media saved = tx.execute(s -> media.findByObjectKey(key)
        .orElseGet(() -> save(Media.of(productId, optionValueId, key, type, info.size()))));
    return new MediaView(saved.getId(), storage.publicUrl(saved.displayKey()));
  }

  public void delete(Long id) {
    String key = tx.execute(s -> {
      Media found = Preconditions.requireFound(media.findById(id), "Image", id);
      media.delete(found);
      media.flush();
      products.productChanged(found.getProductId());
      return found.getObjectKey();
    });
    try {
      var keys = new ArrayList<>(List.of(key));
      keys.addAll(Renditions.allKeys(key));
      storage.delete(keys);
    } catch (RuntimeException e) {
      log.warn("Image {} is gone from the shop, but its files could not be deleted", id, e);
    }
  }

  private Media save(Media image) {
    products.requireProduct(image.getProductId(), image.getOptionValueId());
    media.saveAndFlush(image);
    events.publish(new MediaUploadedEvent(
        image.getId(), image.getProductId(), image.getObjectKey(), image.getContentType()));
    products.productChanged(image.getProductId());
    return image;
  }

  /** The tenant is part of the key, so a key of another shop can never pass. */
  private static String prefix(Long productId) {
    return "tenants/%s/products/%d/".formatted(TenantContext.require(), productId);
  }

  private static ImageType requireImage(String contentType) {
    var type = ImageType.of(contentType);
    Preconditions.check(type.isPresent(), "Use a JPEG, PNG, WebP or AVIF image");
    return type.orElseThrow();
  }

  private static void requireSize(long size) {
    Preconditions.check(size > 0 && size <= MAX_BYTES, "Image must be under 10 MB");
  }
}
