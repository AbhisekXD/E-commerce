package com.shop.common.bloom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

class RedisBloomFilterTest {

  private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final RedisBloomFilter filter =
      new RedisBloomFilter("test", new BloomProperties.Spec(100, 0.01), redis, meters);

  @Test
  void answersMaybeWhileRedisIsDown() {
    when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class)))
        .thenThrow(new RedisConnectionFailureException("down"));
    boolean answer = TenantContext.callAs(new TenantId(UUID.randomUUID()), () -> filter.mightContain("x"));
    assertThat(answer).isTrue();
    assertThat(meters.counter("bloom.check", "filter", "test", "result", "error").count()).isOne();
  }
}
