package com.shop.support;

import org.testcontainers.containers.MongoDBContainer;

/** One MongoDB container per JVM. */
public final class TestMongo {

  private static final MongoDBContainer CONTAINER = new MongoDBContainer("mongo:7");

  static {
    CONTAINER.start();
  }

  private TestMongo() {}

  public static String uri() {
    return CONTAINER.getReplicaSetUrl("catalog");
  }
}
