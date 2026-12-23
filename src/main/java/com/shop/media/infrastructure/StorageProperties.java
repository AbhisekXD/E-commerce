package com.shop.media.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.storage")
record StorageProperties(String endpoint, String publicBaseUrl, String region, String accessKey, String secretKey,
    String mediaBucket, String privateBucket) {

  /** Keeps the credentials out of logs. */
  @Override
  public String toString() {
    return "StorageProperties[endpoint=%s, mediaBucket=%s]".formatted(endpoint, mediaBucket);
  }
}
