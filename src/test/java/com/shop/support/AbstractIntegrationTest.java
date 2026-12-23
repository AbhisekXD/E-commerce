package com.shop.support;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Base for tests that need the whole application and real infrastructure.
 *
 * <p>PostgreSQL, Redis and MongoDB are real. Kafka and Elasticsearch are switched off here, because they
 * need a lot of memory; events stay in the outbox. Tests that need them extend {@link AbstractMessagingTest}.
 *
 * <p>Containers are started once per JVM and shared by every subclass. To add a store, start it in
 * its own holder like {@link TestDatabase} and register its properties below.
 *
 * <p>{@code @ServiceConnection} is deliberately not used for PostgreSQL: it would log the app in as
 * the container's superuser, which bypasses Row-Level Security and would make isolation tests pass
 * for the wrong reason.
 */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class AbstractIntegrationTest {

  protected static final String INTERNAL_TOKEN = java.util.UUID.randomUUID().toString();

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", TestDatabase::jdbcUrl);
    registry.add("DB_OWNER_USER", () -> TestDatabase.OWNER);
    registry.add("DB_PASSWORD", () -> TestDatabase.OWNER_PASSWORD);
    registry.add("DB_APP_PASSWORD", () -> TestDatabase.APP_PASSWORD);
    registry.add("DB_PLATFORM_PASSWORD", () -> TestDatabase.PLATFORM_PASSWORD);
    registry.add("spring.data.redis.host", TestRedis::host);
    registry.add("spring.data.redis.port", TestRedis::port);
    registry.add("INTERNAL_API_TOKEN", () -> INTERNAL_TOKEN);
    registry.add("spring.data.mongodb.uri", TestMongo::uri);
    registry.add("app.messaging.relay-enabled", () -> false);
    registry.add("spring.kafka.bootstrap-servers", () -> "localhost:1");
    registry.add("spring.kafka.listener.auto-startup", () -> false);
    registry.add("spring.kafka.admin.auto-create", () -> false);
    registry.add("spring.elasticsearch.uris", () -> "http://localhost:1");
    // Keys are fetched on first use, so no identity provider is needed to start the context.
    registry.add(
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri", () -> "http://localhost:1/certs");
  }
}
