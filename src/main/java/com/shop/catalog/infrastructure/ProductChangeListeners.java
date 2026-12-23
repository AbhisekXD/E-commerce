package com.shop.catalog.infrastructure;

import com.shop.common.bloom.MembershipFilter;
import com.shop.common.cache.CacheNames;
import com.shop.common.cache.TenantCache;
import com.shop.common.event.ProductChangedEvent;
import com.shop.common.messaging.EventDelivery;
import com.shop.common.messaging.Topics;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Keeps the slug filter and the product page cache in step with the catalog. */
@Component
@RequiredArgsConstructor
@Slf4j
class ProductChangeListeners {

  private static final String BLOOM_GROUP = "bloom-updater";
  private static final String CACHE_GROUP = "cache-invalidator";

  private final EventDelivery delivery;
  private final MembershipFilter slugs;
  private final TenantCache cache;

  /**
   * Runs before the commit, so a new product is never answered with 404 while its event is on the
   * way. After a rollback the slug stays in the filter, which costs one database lookup at most.
   */
  @EventListener
  void beforeCommit(ProductChangedEvent event) {
    try {
      slugs.add(List.of(event.slug()));
    } catch (DataAccessException e) {
      log.warn("Slug filter not updated yet, the event will do it: {}", e.getMessage());
    }
  }

  /** At once, so sellers see their own change; the event evicts again in case a reader raced with the commit. */
  @TransactionalEventListener
  void afterCommit(ProductChangedEvent event) {
    try {
      cache.evict(CacheNames.PRODUCT_PAGE, event.slug());
    } catch (DataAccessException e) {
      log.warn("Product page not evicted yet, the event will do it: {}", e.getMessage());
    }
  }

  @KafkaListener(topics = Topics.CATALOG, groupId = BLOOM_GROUP)
  void updateFilter(ConsumerRecord<String, String> message) {
    delivery.deliver(BLOOM_GROUP, message, event -> {
      if (event instanceof ProductChangedEvent changed) {
        slugs.add(List.of(changed.slug()));
      }
    });
  }

  @KafkaListener(topics = Topics.CATALOG, groupId = CACHE_GROUP)
  void evictPage(ConsumerRecord<String, String> message) {
    delivery.deliver(CACHE_GROUP, message, event -> {
      if (event instanceof ProductChangedEvent changed) {
        cache.evict(CacheNames.PRODUCT_PAGE, changed.slug());
      }
    });
  }
}
