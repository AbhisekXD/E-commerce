package com.shop.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ConnectionLimiterTest {

  private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();

  @Test
  void limitsEachKeyAndForgetsItWhenTheLastConnectionCloses() {
    ConnectionLimiter limiter = new ConnectionLimiter(Fixtures.properties(8, 10), metrics);
    ConnectionLimiter.Lease first = limiter.acquire("a", 1);

    assertThatExceptionOfType(TooManyConnectionsException.class).isThrownBy(() -> limiter.acquire("a", 1))
        .satisfies(e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
    ConnectionLimiter.Lease other = limiter.acquire("b", 1);
    assertThat(limiter.open()).isEqualTo(2);
    assertThat(metrics.get("live.connections").gauge().value()).isEqualTo(2);

    first.close();
    first.close();
    other.close();
    assertThat(limiter.open()).isZero();
    assertThat(limiter.trackedKeys()).isZero();
  }

  @Test
  void neverExceedsTheTotalUnderContention() throws Exception {
    ConnectionLimiter limiter = new ConnectionLimiter(Fixtures.properties(8, 50), metrics);
    AtomicInteger accepted = new AtomicInteger();
    AtomicInteger full = new AtomicInteger();
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      for (int i = 0; i < 500; i++) {
        String key = "k" + i;
        pool.submit(() -> {
          try {
            limiter.acquire(key, 1);
            accepted.incrementAndGet();
          } catch (TooManyConnectionsException e) {
            if (e.getStatus() == HttpStatus.SERVICE_UNAVAILABLE) {
              full.incrementAndGet();
            }
          }
        });
      }
    }
    assertThat(accepted.get()).isLessThanOrEqualTo(50).isEqualTo(limiter.open());
    assertThat(accepted.get() + full.get()).isEqualTo(500);
  }
}
