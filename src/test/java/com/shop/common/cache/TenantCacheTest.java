package com.shop.common.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class TenantCacheTest {

  @Test
  @SuppressWarnings("unchecked")
  void loadsDirectlyWhileRedisIsDown() {
    var redis = mock(StringRedisTemplate.class);
    ValueOperations<String, String> values = mock(ValueOperations.class);
    when(redis.opsForValue()).thenReturn(values);
    when(values.get(anyString())).thenThrow(new RedisConnectionFailureException("down"));
    var cache = new TenantCache(redis, new ObjectMapper(), new SimpleMeterRegistry());

    String value = TenantContext.callAs(new TenantId(UUID.randomUUID()),
        () -> cache.get("c", "k", String.class, Duration.ofMinutes(1), () -> "loaded"));

    assertThat(value).isEqualTo("loaded");
  }
}
