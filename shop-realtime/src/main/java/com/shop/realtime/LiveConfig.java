package com.shop.realtime;

import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.ReactiveRedisConnectionFactory;
import org.springframework.data.redis.listener.ReactiveRedisMessageListenerContainer;
import org.springframework.web.reactive.config.CorsRegistry;
import org.springframework.web.reactive.config.WebFluxConfigurer;

@Configuration
@RequiredArgsConstructor
class LiveConfig implements WebFluxConfigurer {

  private final LiveProperties properties;

  /** Any other origin gets 403, so a foreign site cannot use a visitor's ticket cookie. */
  @Override
  public void addCorsMappings(CorsRegistry registry) {
    registry.addMapping("/live/**")
        .allowedOriginPatterns(properties.allowedOriginPatterns().toArray(String[]::new))
        .allowedMethods("GET")
        .allowCredentials(true);
  }

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean(destroyMethod = "destroy")
  ReactiveRedisMessageListenerContainer liveMessages(ReactiveRedisConnectionFactory connections) {
    return new ReactiveRedisMessageListenerContainer(connections);
  }
}
