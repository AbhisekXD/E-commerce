package com.shop.catalog.infrastructure;

import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.mongo.MongoClientSettingsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class MongoConfig {

  /** The driver's default is to wait 30 seconds for a server. */
  @Bean
  MongoClientSettingsBuilderCustomizer mongoTimeouts() {
    return settings -> settings
        .applyToClusterSettings(c -> c.serverSelectionTimeout(3, TimeUnit.SECONDS))
        .applyToSocketSettings(s -> s.connectTimeout(3, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS));
  }
}
