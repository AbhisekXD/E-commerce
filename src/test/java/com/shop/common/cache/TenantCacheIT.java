package com.shop.common.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.common.redis.TenantKeys;
import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import com.shop.support.AbstractIntegrationTest;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class TenantCacheIT extends AbstractIntegrationTest {

  private static final Duration TTL = Duration.ofMinutes(1);

  record Page(String name, int count) {}

  @Autowired TenantCache cache;
  @Autowired StringRedisTemplate redis;
  private final TenantId shop = new TenantId(UUID.randomUUID());
  private final AtomicInteger loads = new AtomicInteger();

  private Page get(TenantId tenant, String key) {
    return TenantContext.callAs(tenant,
        () -> cache.get("page", key, Page.class, TTL, () -> new Page(key, loads.incrementAndGet())));
  }

  @Test
  void loadsOnceUntilEvictedAndExpires() {
    assertThat(get(shop, "a")).isEqualTo(new Page("a", 1));
    assertThat(get(shop, "a")).isEqualTo(new Page("a", 1));
    TenantContext.runAs(shop, () -> {
      assertThat(redis.getExpire(TenantKeys.of("cache:page:a"))).isBetween(50L, 66L);
      cache.evict("page", "a");
    });
    assertThat(get(shop, "a")).isEqualTo(new Page("a", 2));
  }

  @Test
  void shopsHaveTheirOwnEntries() {
    get(shop, "a");
    assertThat(get(new TenantId(UUID.randomUUID()), "a").count()).isEqualTo(2);
  }

  @Test
  void manyCallersCauseOneLoad() throws Exception {
    Supplier<Page> slow = () -> {
      sleep(100);
      return new Page("hot", loads.incrementAndGet());
    };
    Callable<Page> call = () -> TenantContext.callAs(shop, () -> cache.get("page", "hot", Page.class, TTL, slow));
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      for (Future<Page> f : executor.invokeAll(IntStream.range(0, 30).mapToObj(i -> call).toList())) {
        assertThat(f.get()).isEqualTo(new Page("hot", 1));
      }
    }
    assertThat(loads).hasValue(1);
  }

  @Test
  void aFailedLoadIsNotCachedAndDoesNotBlockTheNext() {
    TenantContext.runAs(shop, () -> assertThatThrownBy(() -> cache.get("page", "x", Page.class, TTL, () -> {
      throw new IllegalStateException("database down");
    })).hasMessage("database down"));
    assertThat(get(shop, "x").count()).isOne();
  }

  @Test
  void anEntryInAnotherFormatIsLoadedAgain() {
    TenantContext.runAs(shop, () -> redis.opsForValue().set(TenantKeys.of("cache:page:old"), "[1,2]", TTL));
    assertThat(get(shop, "old").count()).isOne();
    assertThat(get(shop, "old").count()).isOne();
  }

  private static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  @Test
  void aValueThatMayNotBeCachedIsLoadedAgain() {
    var loads = new java.util.concurrent.atomic.AtomicInteger();
    TenantContext.runAs(new com.shop.common.tenant.TenantId(java.util.UUID.randomUUID()), () -> {
      for (int i = 0; i < 2; i++) {
        cache.get("page", "partial", String.class, TTL, () -> "partial " + loads.incrementAndGet(), v -> false);
      }
    });
    assertThat(loads).hasValue(2);
  }
}
