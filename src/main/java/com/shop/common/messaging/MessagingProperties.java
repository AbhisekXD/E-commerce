package com.shop.common.messaging;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param relayEnabled whether this instance publishes outbox rows to Kafka */
@ConfigurationProperties(prefix = "app.messaging")
public record MessagingProperties(boolean relayEnabled, Retry retry) {

  /** How often a failing consumer tries again before the message goes to the dead-letter topic. */
  public record Retry(int maxRetries, Duration initialInterval, Duration maxInterval) {}
}
