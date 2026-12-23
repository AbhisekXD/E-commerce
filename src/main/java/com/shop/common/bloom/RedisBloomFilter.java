package com.shop.common.bloom;

import com.shop.common.redis.TenantKeys;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * A Bloom filter in a Redis bitmap, shared by all instances. If Redis is down or was emptied, the
 * answer is "maybe" and the database decides.
 */
public class RedisBloomFilter implements MembershipFilter {

  private static final int MAX_BITS_PER_CALL = 5_000;
  private static final long NOT_READY = 2;
  private static final long ABSENT = 0;

  /** The marker and the bits are read together, so a flush in between cannot look like "absent". */
  private static final RedisScript<Long> CHECK = RedisScript.of("""
      if redis.call('EXISTS', KEYS[2]) == 0 then return 2 end
      for _, bit in ipairs(ARGV) do
        if redis.call('GETBIT', KEYS[1], bit) == 0 then return 0 end
      end
      return 1""", Long.class);

  private static final RedisScript<Long> ADD = RedisScript.of("""
      for _, bit in ipairs(ARGV) do redis.call('SETBIT', KEYS[1], bit, 1) end
      return #ARGV""", Long.class);

  private final String name;
  private final long bits;
  private final int hashes;
  private final StringRedisTemplate redis;
  private final MeterRegistry meters;

  public RedisBloomFilter(String name, BloomProperties.Spec spec, StringRedisTemplate redis, MeterRegistry meters) {
    this.name = name;
    this.redis = redis;
    this.meters = meters;
    double ln2 = Math.log(2);
    this.bits = (long) Math.ceil(-spec.expectedInsertions() * Math.log(spec.falsePositiveRate()) / (ln2 * ln2));
    this.hashes = Math.max(1, (int) Math.round((double) bits / spec.expectedInsertions() * ln2));
  }

  @Override
  public boolean mightContain(String value) {
    Long answer;
    try {
      answer = redis.execute(CHECK, List.of(bitsKey(), readyKey()), positions(value).toArray());
    } catch (DataAccessException e) {
      count("error");
      return true;
    }
    if (answer == null || answer == NOT_READY) {
      count("not_ready");
      return true;
    }
    count(answer == ABSENT ? "no" : "maybe");
    return answer != ABSENT;
  }

  @Override
  public void add(Collection<String> values) {
    List<String> batch = new ArrayList<>();
    for (String value : values) {
      batch.addAll(positions(value));
      if (batch.size() >= MAX_BITS_PER_CALL) {
        redis.execute(ADD, List.of(bitsKey()), batch.toArray());
        batch.clear();
      }
    }
    if (!batch.isEmpty()) {
      redis.execute(ADD, List.of(bitsKey()), batch.toArray());
    }
  }

  @Override
  public void markReady() {
    redis.opsForValue().set(readyKey(), "1");
  }

  @Override
  public boolean isReady() {
    return Boolean.TRUE.equals(redis.hasKey(readyKey()));
  }

  /** Two halves of one strong hash give as many independent positions as needed. */
  private List<String> positions(String value) {
    ByteBuffer hash = ByteBuffer.wrap(sha256(value));
    long first = hash.getLong();
    long second = hash.getLong() | 1;
    List<String> positions = new ArrayList<>(hashes);
    for (int i = 0; i < hashes; i++) {
      positions.add(Long.toString(Math.floorMod(first + i * second, bits)));
    }
    return positions;
  }

  private String bitsKey() {
    return TenantKeys.of("bloom:" + name + ":" + bits + "x" + hashes);
  }

  private String readyKey() {
    return bitsKey() + ":ready";
  }

  private void count(String result) {
    meters.counter("bloom.check", "filter", name, "result", result).increment();
  }

  private static byte[] sha256(String value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every JDK has SHA-256", e);
    }
  }
}
