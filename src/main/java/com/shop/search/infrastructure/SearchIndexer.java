package com.shop.search.infrastructure;

import com.shop.common.event.ProductChangedEvent;
import com.shop.common.messaging.EventDelivery;
import com.shop.common.messaging.Topics;
import com.shop.search.application.ProductIndex;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class SearchIndexer {

  private static final String GROUP = "search-indexer";

  private final EventDelivery delivery;
  private final ProductIndex index;

  @KafkaListener(topics = Topics.CATALOG, groupId = GROUP)
  void on(ConsumerRecord<String, String> message) {
    delivery.deliver(GROUP, message, event -> {
      if (event instanceof ProductChangedEvent changed) {
        index.save(changed);
      }
    });
  }
}
