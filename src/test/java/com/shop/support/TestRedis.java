package com.shop.support;

import org.testcontainers.containers.GenericContainer;

/** One Redis container per JVM. */
public final class TestRedis {

  private static final int PORT = 6379;
  private static final GenericContainer<?> CONTAINER = new GenericContainer<>("redis:7-alpine").withExposedPorts(PORT);

  static {
    CONTAINER.start();
  }

  private TestRedis() {}

  public static String host() {
    return CONTAINER.getHost();
  }

  public static int port() {
    return CONTAINER.getMappedPort(PORT);
  }
}
