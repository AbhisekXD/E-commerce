package com.shop.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.lifecycle.Startables;

/** Redis and MongoDB, one container each per JVM. */
final class TestStores {

  private static final int REDIS_PORT = 6379;
  private static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7-alpine").withExposedPorts(REDIS_PORT);
  private static final MongoDBContainer MONGO = new MongoDBContainer("mongo:7");

  static {
    Startables.deepStart(REDIS, MONGO).join();
  }

  private TestStores() {}

  static void register(DynamicPropertyRegistry registry) {
    registry.add("spring.data.redis.host", REDIS::getHost);
    registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(REDIS_PORT));
    registry.add("spring.data.mongodb.uri", () -> MONGO.getReplicaSetUrl("catalog"));
  }
}
