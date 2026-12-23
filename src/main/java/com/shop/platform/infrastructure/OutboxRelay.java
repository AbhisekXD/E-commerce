package com.shop.platform.infrastructure;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.common.messaging.EventEnvelope;
import com.shop.common.messaging.EventHeaders;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Publishes outbox rows of all shops to Kafka. A row counts as published only after Kafka
 * acknowledged it, so a crash means sending again, never losing an event.
 *
 * <p>Order per aggregate is kept by taking only the oldest waiting row of each aggregate in a round.
 * A row that cannot be sent holds back its own aggregate and nothing else. It is retried until it
 * succeeds: a long Kafka outage must not lose events. The gauges in {@link OutboxMetrics} show it.
 */
@Component
@ConditionalOnProperty(name = "app.messaging.relay-enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class OutboxRelay {

  private static final int BATCH = 200;
  /** Longer than the producer's own delivery timeout, so a send is settled when the wait ends. */
  private static final Duration SEND_TIMEOUT = Duration.ofSeconds(15);
  /** Well below the lock time, which must not run out while a round is in progress. */
  private static final Duration MAX_RUN = Duration.ofSeconds(20);
  private static final int MAX_BACKOFF_SECONDS = 60;
  private static final int MAX_ERROR_LENGTH = 500;

  private final PlatformDatabase db;
  private final KafkaTemplate<String, String> kafka;
  private final ObjectMapper json;
  private final Clock clock;

  record Row(long id, UUID tenantId, UUID eventId, String topic, String aggregateId, String type, String payload,
      String traceId, Instant createdAt, int attempts) {}

  @Scheduled(fixedDelayString = "${app.messaging.relay-interval:PT0.2S}")
  @SchedulerLock(name = "outbox-relay", lockAtMostFor = "PT1M")
  public void drain() {
    Instant stopAt = clock.instant().plus(MAX_RUN);
    boolean more = true;
    while (more && clock.instant().isBefore(stopAt)) {
      more = db.inTransaction(this::publishRound);
    }
  }

  /** Returns whether another round is worthwhile now. */
  private boolean publishRound() {
    List<Row> rows = claim();
    List<CompletableFuture<?>> sends = rows.stream().<CompletableFuture<?>>map(this::send).toList();
    long deadline = System.nanoTime() + SEND_TIMEOUT.toNanos();
    boolean allSent = true;
    for (int i = 0; i < rows.size(); i++) {
      Row row = rows.get(i);
      try {
        sends.get(i).get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
        db.jdbc().sql("UPDATE outbox_events SET published_at = now(), last_error = NULL WHERE id = ?")
            .param(row.id()).update();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException("Interrupted while publishing the outbox", e);
      } catch (ExecutionException | TimeoutException e) {
        allSent = false;
        retryLater(row, e.getCause() == null ? e : e.getCause());
      }
    }
    return allSent && !rows.isEmpty();
  }

  private List<Row> claim() {
    return db.jdbc().sql("""
            SELECT o.* FROM outbox_events o
            WHERE o.published_at IS NULL AND o.next_try_at <= now()
              AND NOT EXISTS (
                SELECT 1 FROM outbox_events earlier
                WHERE earlier.tenant_id = o.tenant_id AND earlier.topic = o.topic
                  AND earlier.aggregate_id = o.aggregate_id AND earlier.id < o.id
                  AND earlier.published_at IS NULL)
            ORDER BY o.id
            LIMIT ?
            FOR UPDATE OF o SKIP LOCKED""")
        .param(BATCH).query(OutboxRelay::map).list();
  }

  private CompletableFuture<?> send(Row row) {
    try {
      return kafka.send(message(row));
    } catch (RuntimeException e) { // e.g. no broker reachable
      return CompletableFuture.failedFuture(e);
    }
  }

  private ProducerRecord<String, String> message(Row row) {
    try {
      JsonNode data = EventEnvelope.exactReader(json).readTree(row.payload());
      String body = json.writeValueAsString(
          new EventEnvelope(row.eventId(), row.type(), row.aggregateId(), row.createdAt(), row.traceId(), data));
      var message = new ProducerRecord<>(row.topic(), row.tenantId() + ":" + row.aggregateId(), body);
      message.headers()
          .add(EventHeaders.EVENT_ID, bytes(row.eventId()))
          .add(EventHeaders.EVENT_TYPE, bytes(row.type()))
          .add(EventHeaders.TENANT_ID, bytes(row.tenantId()));
      return message;
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Outbox row " + row.id() + " is not valid JSON", e);
    }
  }

  private void retryLater(Row row, Throwable error) {
    int delay = Math.min(MAX_BACKOFF_SECONDS, 1 << Math.min(row.attempts(), 6));
    String reason = String.valueOf(error);
    db.jdbc().sql("""
            UPDATE outbox_events
            SET attempts = attempts + 1, next_try_at = now() + make_interval(secs => ?), last_error = ?
            WHERE id = ?""")
        .params(delay, reason.substring(0, Math.min(reason.length(), MAX_ERROR_LENGTH)), row.id()).update();
    log.warn("Outbox event {} not published (attempt {}), next try in {} s: {}",
        row.eventId(), row.attempts() + 1, delay, reason);
  }

  private static byte[] bytes(Object value) {
    return value.toString().getBytes(StandardCharsets.UTF_8);
  }

  private static Row map(ResultSet rs, int index) throws SQLException {
    return new Row(rs.getLong("id"), rs.getObject("tenant_id", UUID.class), rs.getObject("event_id", UUID.class),
        rs.getString("topic"), rs.getString("aggregate_id"), rs.getString("event_type"), rs.getString("payload"),
        rs.getString("trace_id"), rs.getObject("created_at", OffsetDateTime.class).toInstant(), rs.getInt("attempts"));
  }
}
