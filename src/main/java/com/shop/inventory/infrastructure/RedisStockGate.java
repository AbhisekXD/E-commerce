package com.shop.inventory.infrastructure;

import com.shop.common.tenant.TenantContext;
import com.shop.inventory.application.StockGateLoader;
import com.shop.inventory.application.port.StockGate;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Atomic counters in front of the inventory row locks. When Redis is down or a counter is missing the
 * answer is UNAVAILABLE and the caller goes straight to PostgreSQL, which is always correct.
 *
 * <p>The tenant id is the cluster hash tag, so all keys of one script call share a slot.
 */
@Component
@Slf4j
class RedisStockGate implements StockGate, StockGateLoader {

  /** Longer than a reservation is held, so a late release still finds what the order took. */
  private static final Duration ORDER_TTL = Duration.ofMinutes(30);

  /** Longer than several reconciliations; counters of closed shops disappear by themselves. */
  private static final Duration COUNTER_TTL = Duration.ofHours(1);

  private final StringRedisTemplate redis;
  private final RedisScript<Long> acquire = RedisScript.of(new ClassPathResource("redis/acquire_stock.lua"), Long.class);
  private final RedisScript<Long> release = RedisScript.of(new ClassPathResource("redis/release_stock.lua"), Long.class);

  RedisStockGate(StringRedisTemplate redis) {
    this.redis = redis;
  }

  @Override
  public Result tryAcquire(String gateKey, Map<Long, Integer> quantityByVariant) {
    var keys = new ArrayList<String>();
    var args = new ArrayList<String>();
    new TreeMap<>(quantityByVariant).forEach((variantId, quantity) -> {
      keys.add(stockKey(variantId));
      args.add(quantity.toString());
    });
    keys.add(orderKey(gateKey));
    args.add(String.valueOf(ORDER_TTL.toSeconds()));
    try {
      Long answer = redis.execute(acquire, keys, args.toArray());
      if (answer == null || answer < 0) {
        return Result.UNAVAILABLE;
      }
      return answer == 1 ? Result.ACQUIRED : Result.SOLD_OUT;
    } catch (DataAccessException e) {
      log.warn("Stock gate unavailable, using row locks only: {}", e.getMessage());
      return Result.UNAVAILABLE;
    }
  }

  @Override
  public void release(String gateKey) {
    try {
      redis.execute(release, List.of(orderKey(gateKey)));
    } catch (DataAccessException e) {
      log.warn("Gate release failed, the reconciler will correct it: {}", e.getMessage());
    }
  }

  @Override
  public void load(Map<Long, Integer> availableByVariant) {
    try {
      redis.executePipelined(new SessionCallback<>() {
        @Override
        @SuppressWarnings("unchecked")
        public <K, V> Object execute(RedisOperations<K, V> ops) {
          var strings = ((RedisOperations<String, String>) ops).opsForValue();
          availableByVariant.forEach((id, available) ->
              strings.set(stockKey(id), available.toString(), COUNTER_TTL));
          return null;
        }
      });
    } catch (DataAccessException e) {
      log.warn("Could not load the stock gate: {}", e.getMessage());
    }
  }

  static String stockKey(Long variantId) {
    return prefix() + "stock:" + variantId;
  }

  static String orderKey(String gateKey) {
    return prefix() + "stock:order:" + gateKey;
  }

  private static String prefix() {
    return "t:{" + TenantContext.require() + "}:";
  }
}
