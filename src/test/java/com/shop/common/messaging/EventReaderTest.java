package com.shop.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.shop.common.event.DomainEvent;
import com.shop.common.event.MediaUploadedEvent;
import com.shop.common.event.NotificationCreatedEvent;
import com.shop.common.event.OrderStatusChangedEvent;
import com.shop.common.event.PaymentCapturedEvent;
import com.shop.common.event.PaymentFailedEvent;
import com.shop.common.event.ProductChangedEvent;
import com.shop.common.event.StockStatusChangedEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class EventReaderTest {

  private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
  private final EventReader reader = new EventReader(json);

  static Stream<DomainEvent> everyEvent() {
    return Stream.of(
        new ProductChangedEvent(1L, "tee", "Tee", 2L, "Shirts", true, new BigDecimal("499.00"),
            new BigDecimal("599.50"), "Soft", null, 3),
        new StockStatusChangedEvent(1L, 2L, "LOW_STOCK", 4),
        new OrderStatusChangedEvent(5L, 6L, "sub", "PAID", new BigDecimal("1048.00"), 1),
        new PaymentCapturedEvent(5L, 7L, 104800, "INR"),
        new PaymentFailedEvent(5L, 7L, "declined"),
        new NotificationCreatedEvent(8L, 6L, "sub", "Title", "/orders/5"),
        new MediaUploadedEvent(9L, 1L, "key", "image/webp"));
  }

  @ParameterizedTest
  @MethodSource("everyEvent")
  void readsBackWhatWasWritten(DomainEvent event) throws Exception {
    var envelope = new EventEnvelope(UUID.randomUUID(), event.getClass().getSimpleName(), event.aggregateId(),
        Instant.EPOCH, null, EventEnvelope.exactReader(json).readTree(json.writeValueAsString(event)));
    assertThat(reader.read(json.writeValueAsString(envelope))).isEqualTo(event);
  }

  @ParameterizedTest
  @MethodSource("everyEvent")
  void everyEventGoesToATopicThatExists(DomainEvent event) {
    assertThat(Topics.ALL).extracting(Topics.Spec::name).contains(event.topic());
  }

  @ParameterizedTest
  @ValueSource(strings = {"not json", "{}", "{\"type\":\"java.lang.Runtime\",\"data\":{}}", "{\"type\":\"PaymentFailedEvent\"}"})
  void rejectsWhatCanNeverBeRead(String body) {
    assertThatIllegalArgumentException().isThrownBy(() -> reader.read(body));
  }

  @Test
  void unknownFieldsOfANewerSenderAreIgnored() {
    var body = """
        {"type":"PaymentFailedEvent","added":1,"data":{"orderId":5,"paymentId":7,"reason":"declined"}}""";
    assertThat(reader.read(body)).isEqualTo(new PaymentFailedEvent(5L, 7L, "declined"));
  }
}
