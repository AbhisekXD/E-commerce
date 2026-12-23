package com.shop.common.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import java.time.Instant;
import java.util.UUID;

/** The Kafka message body. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EventEnvelope(UUID eventId, String type, String aggregateId, Instant occurredAt, String traceId,
    JsonNode data) {

  /** Reads amounts as they were written: 499.00 stays 499.00 and never becomes a floating-point number. */
  public static ObjectReader exactReader(ObjectMapper json) {
    return json.reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
        .without(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES);
  }
}
