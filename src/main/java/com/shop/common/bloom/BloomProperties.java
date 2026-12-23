package com.shop.common.bloom;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.bloom")
public record BloomProperties(Spec productSlugs) {

  /** Sizes are per tenant. Changing one starts a new, empty filter, which is then filled again. */
  public record Spec(long expectedInsertions, double falsePositiveRate) {}
}
