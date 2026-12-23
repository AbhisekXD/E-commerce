package com.shop.common.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.common.event.DomainEvent;
import com.shop.common.event.MediaUploadedEvent;
import com.shop.common.event.NotificationCreatedEvent;
import com.shop.common.event.OrderStatusChangedEvent;
import com.shop.common.event.PaymentCapturedEvent;
import com.shop.common.event.PaymentFailedEvent;
import com.shop.common.event.ProductChangedEvent;
import com.shop.common.event.StockStatusChangedEvent;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Turns a message body into its event. Only the types listed here can ever be created from a message. */
@Component
@RequiredArgsConstructor
class EventReader {

  private static final Map<String, Class<? extends DomainEvent>> TYPES = Stream.of(
          ProductChangedEvent.class, StockStatusChangedEvent.class, OrderStatusChangedEvent.class,
          PaymentCapturedEvent.class, PaymentFailedEvent.class, NotificationCreatedEvent.class,
          MediaUploadedEvent.class)
      .collect(Collectors.toUnmodifiableMap(Class::getSimpleName, Function.identity()));

  private final ObjectMapper json;

  /** Throws IllegalArgumentException when the message can never be read, so retrying is pointless. */
  DomainEvent read(String body) {
    try {
      EventEnvelope envelope = EventEnvelope.exactReader(json).forType(EventEnvelope.class).readValue(body);
      Class<? extends DomainEvent> type = envelope.type() == null ? null : TYPES.get(envelope.type());
      if (type == null || envelope.data() == null) {
        throw new IllegalArgumentException("Unknown event type: " + envelope.type());
      }
      return json.treeToValue(envelope.data(), type);
    } catch (JsonProcessingException e) {
      throw new IllegalArgumentException("Unreadable event", e);
    }
  }
}
