package com.shop.common.messaging;

import java.time.Duration;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MessagingProperties.class)
@Slf4j
class KafkaConfig {

  /** Replicas follow the broker default: 1 on a single broker, more once there are more brokers. */
  @Bean
  KafkaAdmin.NewTopics topics() {
    return new KafkaAdmin.NewTopics(Topics.ALL.stream()
        .flatMap(t -> Stream.of(
            topic(t.name(), t.partitions(), t.retention()),
            topic(t.name() + Topics.DLT_SUFFIX, t.partitions(), Topics.DLT_RETENTION)))
        .toArray(NewTopic[]::new));
  }

  private static NewTopic topic(String name, int partitions, Duration retention) {
    return TopicBuilder.name(name).partitions(partitions)
        .config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(retention.toMillis()))
        .build();
  }

  /** Retries with growing pauses, then parks the message with its error in {@code <topic>.DLT} and moves on. */
  @Bean
  DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template, MessagingProperties properties) {
    var deadLetters = new DeadLetterPublishingRecoverer(template,
        (message, e) -> new TopicPartition(message.topic() + Topics.DLT_SUFFIX, message.partition()));
    var backOff = new ExponentialBackOffWithMaxRetries(properties.retry().maxRetries());
    backOff.setInitialInterval(properties.retry().initialInterval().toMillis());
    backOff.setMaxInterval(properties.retry().maxInterval().toMillis());
    var handler = new DefaultErrorHandler((message, e) -> {
      log.error("Giving up on {}-{}@{}, moved to its dead-letter topic", message.topic(), message.partition(),
          message.offset(), e);
      deadLetters.accept(message, e);
    }, backOff);
    handler.addNotRetryableExceptions(IllegalArgumentException.class); // unreadable: trying again cannot help
    return handler;
  }
}
