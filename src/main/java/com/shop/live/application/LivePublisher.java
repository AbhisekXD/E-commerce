package com.shop.live.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.common.event.DomainEvent;
import com.shop.common.event.NotificationCreatedEvent;
import com.shop.common.event.OrderStatusChangedEvent;
import com.shop.common.event.StockStatusChangedEvent;
import com.shop.common.messaging.EventDelivery;
import com.shop.common.messaging.Topics;
import com.shop.common.tenant.TenantContext;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Passes events on to the Redis channels the shop-realtime service listens to. */
@Component
@RequiredArgsConstructor
class LivePublisher {

  private static final String GROUP = "live-publisher";

  private final EventDelivery delivery;
  private final StringRedisTemplate redis;
  private final ObjectMapper json;

  @KafkaListener(topics = {Topics.INVENTORY, Topics.ORDERS, Topics.NOTIFICATIONS}, groupId = GROUP)
  void on(ConsumerRecord<String, String> message) {
    delivery.deliver(GROUP, message, this::publish);
  }

  void publish(DomainEvent event) {
    switch (event) {
      case StockStatusChangedEvent s -> send("product:" + s.productId(),
          new LiveMessage("stock", s.variantId().toString(), Map.of("status", s.status()), s.version()));
      case OrderStatusChangedEvent o -> send("user:" + o.customerSubject(),
          new LiveMessage("order", o.orderId().toString(), Map.of("status", o.status()), o.version()));
      case NotificationCreatedEvent n -> {
        Map<String, Object> data = new HashMap<>();
        data.put("title", n.title());
        data.put("link", n.link());
        // Notifications never change after creation, so there is only one version.
        send("user:" + n.customerSubject(), new LiveMessage("notification", n.notificationId().toString(), data, 0));
      }
      default -> { /* not shown live */ }
    }
  }

  private void send(String target, LiveMessage message) {
    try {
      redis.convertAndSend("live:t:" + TenantContext.require() + ":" + target, json.writeValueAsString(message));
    } catch (JsonProcessingException e) {
      throw new IllegalArgumentException("Live message cannot be written", e);
    }
  }
}
