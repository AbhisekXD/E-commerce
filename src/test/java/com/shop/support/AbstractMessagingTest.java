package com.shop.support;

import java.time.Duration;
import java.util.UUID;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.lifecycle.Startables;

/** The whole application with Kafka and Elasticsearch running: outbox relay and all consumers are active. */
public abstract class AbstractMessagingTest extends AbstractIntegrationTest {

  private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.8.0")
      .withEnv("KAFKA_HEAP_OPTS", "-Xms256m -Xmx384m");
  protected static final ElasticsearchContainer ELASTIC =
      new ElasticsearchContainer("docker.elastic.co/elasticsearch/elasticsearch:8.15.0")
          .withEnv("xpack.security.enabled", "false")
          .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m")
          .withStartupTimeout(Duration.ofMinutes(4)); // slow on a busy machine

  protected static final String WEBHOOK_SECRET = UUID.randomUUID().toString();
  private static final FakeRazorpay RAZORPAY = new FakeRazorpay();

  static {
    Startables.deepStart(KAFKA, ELASTIC).join();
  }

  @DynamicPropertySource
  static void messaging(DynamicPropertyRegistry registry) {
    registry.add("app.messaging.relay-enabled", () -> true);
    registry.add("app.messaging.retry.max-retries", () -> 2);
    registry.add("app.messaging.retry.initial-interval", () -> "100ms");
    registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    registry.add("spring.kafka.listener.auto-startup", () -> true);
    registry.add("spring.kafka.listener.concurrency", () -> 1);
    registry.add("spring.kafka.admin.auto-create", () -> true);
    registry.add("spring.elasticsearch.uris", ELASTIC::getHttpHostAddress);
    registry.add("app.payments.razorpay.base-url", RAZORPAY::url);
    registry.add("app.payments.razorpay.key-id", () -> "test-key");
    registry.add("app.payments.razorpay.key-secret", () -> UUID.randomUUID().toString());
    registry.add("app.payments.razorpay.webhook-secret", () -> WEBHOOK_SECRET);
  }
}
