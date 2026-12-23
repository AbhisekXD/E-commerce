package com.shop.platform.infrastructure;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Alert when the oldest waiting event is more than a minute old. */
@Component
@RequiredArgsConstructor
class OutboxMetrics implements MeterBinder {

  private final PlatformDatabase db;

  @Override
  public void bindTo(MeterRegistry registry) {
    Gauge.builder("outbox.pending", () -> number("SELECT count(*) FROM outbox_events WHERE published_at IS NULL"))
        .description("Events not yet in Kafka").register(registry);
    Gauge.builder("outbox.oldest.pending.age", () -> number("""
            SELECT coalesce(extract(epoch FROM now() - min(created_at)), 0)
            FROM outbox_events WHERE published_at IS NULL"""))
        .baseUnit("seconds").description("Age of the oldest event not yet in Kafka").register(registry);
  }

  /** If the database is unreachable the gauge throws, which Micrometer reports as NaN. */
  private double number(String sql) {
    return db.jdbc().sql(sql).query(Double.class).single();
  }
}
