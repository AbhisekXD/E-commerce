package com.shop.catalog.infrastructure;

import com.shop.common.bloom.BloomProperties;
import com.shop.common.bloom.MembershipFilter;
import com.shop.common.bloom.RedisBloomFilter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(BloomProperties.class)
class SlugFilterConfig {

  /** Lets product pages reject made-up slugs before the cache and the database. */
  @Bean
  MembershipFilter productSlugFilter(BloomProperties properties, StringRedisTemplate redis, MeterRegistry meters) {
    return new RedisBloomFilter("product-slugs", properties.productSlugs(), redis, meters);
  }
}
