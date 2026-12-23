package com.shop.common.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.common.redis.TenantKeys;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Predicate;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Cache-aside in Redis, separate for each shop. When a popular entry is missing, one caller loads it
 * while the others wait briefly. If Redis is down, every call goes to the loader.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TenantCache {

  private static final Duration LOCK_TTL = Duration.ofSeconds(3);
  private static final Duration WAIT_STEP = Duration.ofMillis(25);
  private static final int WAIT_STEPS = 12;
  private static final double JITTER = 0.1;

  private static final RedisScript<Long> UNLOCK = RedisScript.of(
      "if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end return 0", Long.class);

  private final StringRedisTemplate redis;
  private final ObjectMapper json;
  private final MeterRegistry meters;

  /** What the loader throws reaches the caller, and nothing is cached. A null result is not cached either. */
  public <T> T get(String cache, String key, Class<T> type, Duration ttl, Supplier<T> loader) {
    return get(cache, key, type, ttl, loader, value -> true);
  }

  /** Like the other one, but a value that fails {@code cacheable} is returned without being kept. */
  public <T> T get(String cache, String key, Class<T> type, Duration ttl, Supplier<T> loader, Predicate<T> cacheable) {
    String entry = entryKey(cache, key);
    String lock = entry + ":lock";
    String token = UUID.randomUUID().toString();
    boolean locked;
    try {
      Optional<T> hit = read(entry, type);
      if (hit.isPresent()) {
        count(cache, "hit");
        return hit.get();
      }
      count(cache, "miss");
      locked = Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lock, token, LOCK_TTL));
      if (!locked) {
        Optional<T> loadedByOther = awaitOther(entry, type);
        if (loadedByOther.isPresent()) {
          return loadedByOther.get();
        }
      }
    } catch (DataAccessException e) {
      count(cache, "error");
      return loader.get();
    }
    try {
      T value = loader.get();
      if (value != null && cacheable.test(value)) {
        write(entry, value, ttl);
      }
      return value;
    } finally {
      if (locked) {
        unlock(lock, token);
      }
    }
  }

  /** Throws when Redis is down, so that an event consumer tries again. */
  public void evict(String cache, String key) {
    redis.delete(entryKey(cache, key));
  }

  private <T> Optional<T> awaitOther(String entry, Class<T> type) {
    for (int i = 0; i < WAIT_STEPS; i++) {
      LockSupport.parkNanos(WAIT_STEP.toNanos());
      Optional<T> value = read(entry, type);
      if (value.isPresent()) {
        return value;
      }
    }
    return Optional.empty();
  }

  private <T> Optional<T> read(String entry, Class<T> type) {
    String stored = redis.opsForValue().get(entry);
    if (stored == null) {
      return Optional.empty();
    }
    try {
      return Optional.of(json.readValue(stored, type));
    } catch (JsonProcessingException e) {
      log.warn("Ignoring cache entry {} written in another format", entry);
      return Optional.empty();
    }
  }

  private void write(String entry, Object value, Duration ttl) {
    try {
      // Spread out, so entries written together do not all expire together.
      long jitter = (long) (ttl.toMillis() * JITTER * ThreadLocalRandom.current().nextDouble());
      redis.opsForValue().set(entry, json.writeValueAsString(value), ttl.plusMillis(jitter));
    } catch (DataAccessException | JsonProcessingException e) {
      log.warn("Could not cache {}", entry, e);
    }
  }

  private void unlock(String lock, String token) {
    try {
      redis.execute(UNLOCK, List.of(lock), token);
    } catch (DataAccessException e) {
      log.debug("Lock {} is left to expire", lock, e);
    }
  }

  private static String entryKey(String cache, String key) {
    return TenantKeys.of("cache:" + cache + ":" + key);
  }

  private void count(String cache, String result) {
    meters.counter("cache.requests", "cache", cache, "result", result).increment();
  }
}
