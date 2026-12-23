package com.shop.media.infrastructure;

import com.shop.common.event.MediaUploadedEvent;
import com.shop.common.messaging.EventDelivery;
import com.shop.common.messaging.Topics;
import com.shop.media.application.port.RenditionPort;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Resizes confirmed uploads in the background. Finished images are skipped, so repeats are harmless. */
@Component
@RequiredArgsConstructor
class RenditionConsumer {

  private final EventDelivery delivery;
  private final RenditionPort renditions;

  @KafkaListener(topics = Topics.MEDIA, groupId = "image-resizer")
  void on(ConsumerRecord<String, String> message) {
    delivery.deliverRepeatable(message, event -> {
      if (event instanceof MediaUploadedEvent uploaded) {
        renditions.createFor(uploaded.mediaId());
      }
    });
  }
}
