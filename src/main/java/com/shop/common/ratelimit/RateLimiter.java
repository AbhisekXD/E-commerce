package com.shop.common.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/** Token buckets in Redis, shared by all instances. Without Redis requests pass: limits are not worth an outage. */
@Component
@Slf4j
public class RateLimiter {

  /** All keys of one call must share a hash tag. */
  public record Bucket(String key, int capacity, Duration window) {}

  private static final RedisScript<Long> SCRIPT = RedisScript.of(new ClassPathResource("redis/rate-limit.lua"), Long.class);
  private static final long PAUSE_AFTER_FAILURE_MS = 5_000;

  private final StringRedisTemplate redis;
  private final Clock clock;
  private volatile long pausedUntil;

  RateLimiter(StringRedisTemplate redis, Clock clock) {
    this.redis = redis;
    this.clock = clock;
  }

  /** Zero when the request may go on, otherwise how long to wait. */
  public Duration tryConsume(List<Bucket> buckets) {
    if (clock.millis() < pausedUntil) {
      return Duration.ZERO;
    }
    var args = new ArrayList<String>();
    for (Bucket b : buckets) {
      args.add(Integer.toString(b.capacity()));
      args.add(Long.toString(b.window().toMillis()));
    }
    try {
      Long wait = redis.execute(SCRIPT, buckets.stream().map(Bucket::key).toList(), args.toArray());
      return Duration.ofMillis(wait == null ? 0 : wait);
    } catch (DataAccessException e) {
      pausedUntil = clock.millis() + PAUSE_AFTER_FAILURE_MS;
      log.warn("Rate limits are off for {} ms, Redis failed: {}", PAUSE_AFTER_FAILURE_MS, e.getMessage());
      return Duration.ZERO;
    }
  }
}
