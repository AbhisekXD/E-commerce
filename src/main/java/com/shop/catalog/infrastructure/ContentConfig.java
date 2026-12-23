package com.shop.catalog.infrastructure;

import com.shop.catalog.application.port.ProductContentPort;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ContentConfig {

  /** Used until a content store is present: products simply have no description. */
  @Bean
  @ConditionalOnMissingBean(ProductContentPort.class)
  ProductContentPort noContent() {
    return new ProductContentPort() {
      @Override
      public void save(Long productId, String description, Map<String, String> attributes) {
        // nowhere to keep it
      }

      @Override
      public Optional<Content> find(Long productId) {
        return Optional.empty();
      }
    };
  }
}
