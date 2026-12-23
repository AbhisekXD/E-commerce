package com.shop.realtime;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Caps open streams per pod, and per user or address, so nobody can use up all connections. */
@Component
class ConnectionLimiter {

  private final int maxTotal;
  private final AtomicInteger total;
  private final ConcurrentMap<String, Integer> byKey = new ConcurrentHashMap<>();

  ConnectionLimiter(LiveProperties properties, MeterRegistry metrics) {
    this.maxTotal = properties.maxConnections();
    this.total = metrics.gauge("live.connections", new AtomicInteger());
  }

  /** The returned lease gives the slot back; closing it twice is harmless. */
  Lease acquire(String key, int maxForKey) {
    if (total.incrementAndGet() > maxTotal) {
      total.decrementAndGet();
      throw new TooManyConnectionsException(HttpStatus.SERVICE_UNAVAILABLE);
    }
    int forKey = byKey.merge(key, 1, Integer::sum);
    Lease lease = new Lease(key);
    if (forKey > maxForKey) {
      lease.close();
      throw new TooManyConnectionsException(HttpStatus.TOO_MANY_REQUESTS);
    }
    return lease;
  }

  int open() {
    return total.get();
  }

  int trackedKeys() {
    return byKey.size();
  }

  final class Lease {

    private final String key;
    private final AtomicBoolean closed = new AtomicBoolean();

    private Lease(String key) {
      this.key = key;
    }

    void close() {
      if (closed.compareAndSet(false, true)) {
        byKey.computeIfPresent(key, (k, count) -> count > 1 ? count - 1 : null);
        total.decrementAndGet();
      }
    }
  }
}
