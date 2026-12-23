package com.shop.inventory.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import com.shop.inventory.application.port.StockGate.Result;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

class RedisStockGateTest {

  /** Port 1 refuses connections, as a stopped Redis does. */
  @Test
  void checkoutGoesOnWithoutRedis() {
    var connections = new LettuceConnectionFactory(new RedisStandaloneConfiguration("localhost", 1),
        LettuceClientConfiguration.builder().commandTimeout(Duration.ofMillis(200)).build());
    connections.afterPropertiesSet();
    connections.start();
    var gate = new RedisStockGate(new StringRedisTemplate(connections));
    try {
      TenantContext.runAs(new TenantId(UUID.randomUUID()), () -> {
        assertThat(gate.tryAcquire("order", Map.of(1L, 1))).isEqualTo(Result.UNAVAILABLE);
        assertThatCode(() -> gate.release("order")).doesNotThrowAnyException();
        assertThatCode(() -> gate.load(Map.of(1L, 1))).doesNotThrowAnyException();
      });
    } finally {
      connections.destroy();
    }
  }
}
