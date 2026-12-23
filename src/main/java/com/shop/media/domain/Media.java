package com.shop.media.domain;

import com.shop.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A confirmed product image in object storage. */
@Entity
@Table(name = "media")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Media extends TenantEntity {

  @Column(nullable = false, updatable = false)
  private Long productId;

  private Long optionValueId;

  @Column(nullable = false, updatable = false)
  private String objectKey;

  @Column(nullable = false, updatable = false)
  private String contentType;

  @Column(nullable = false, updatable = false)
  private long sizeBytes;

  @Column(nullable = false)
  private boolean renditionsReady;

  public static Media of(Long productId, Long optionValueId, String objectKey, ImageType type, long sizeBytes) {
    var media = new Media();
    media.productId = productId;
    media.optionValueId = optionValueId;
    media.objectKey = objectKey;
    media.contentType = type.contentType();
    media.sizeBytes = sizeBytes;
    return media;
  }

  /** The key shoppers get: the largest resized copy, which has no camera data, once it exists. */
  public String displayKey() {
    return renditionsReady ? Renditions.key(objectKey, Renditions.LARGEST) : objectKey;
  }
}
