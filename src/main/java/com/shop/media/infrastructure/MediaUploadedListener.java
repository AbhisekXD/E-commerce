package com.shop.media.infrastructure;

import com.shop.common.event.MediaUploadedEvent;
import com.shop.common.tenant.TenantContext;
import com.shop.media.application.port.RenditionPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Resizes in the background while events are delivered in-process. Once they travel through Kafka, a
 * consumer of {@code shop.media.v1} calls {@link RenditionPort} instead and this class goes away.
 */
@Component
@RequiredArgsConstructor
@Slf4j
class MediaUploadedListener {

  private final RenditionPort renditions;

  @TransactionalEventListener
  void on(MediaUploadedEvent event) {
    var tenant = TenantContext.require();
    Thread.ofVirtual().name("rendition-" + event.mediaId())
        .start(() -> TenantContext.runAs(tenant, () -> create(event.mediaId())));
  }

  private void create(Long mediaId) {
    try {
      renditions.createFor(mediaId);
    } catch (RuntimeException e) {
      log.warn("Could not resize image {}, the original stays in use", mediaId, e);
    }
  }
}
