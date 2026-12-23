package com.shop.common.event;

/** An image is in storage and confirmed; resized versions can be made. */
public record MediaUploadedEvent(Long mediaId, Long productId, String objectKey, String contentType) implements DomainEvent {

  @Override
  public String topic() {
    return "shop.media.v1";
  }

  @Override
  public String aggregateId() {
    return String.valueOf(mediaId);
  }
}
