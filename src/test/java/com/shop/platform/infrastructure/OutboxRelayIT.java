package com.shop.platform.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.platform.application.EventHousekeeping;
import com.shop.support.AbstractIntegrationTest;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;

class OutboxRelayIT extends AbstractIntegrationTest {

  @Autowired PlatformDatabase db;
  @Autowired ObjectMapper json;
  @Autowired LockProvider locks;
  @Autowired MeterRegistry meters;
  @Autowired EventHousekeeping housekeeping;

  private TestShop shop;
  private final List<String> sent = new ArrayList<>();
  private String failing = "none";
  private SimpleLock lock;
  private OutboxRelay relay;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void relayWithControllableKafka() {
    shop = TestShops.create();
    // Another test context in this JVM may run the real relay on the same database: keep it out.
    lock = await().atMost(Duration.ofSeconds(30)).until(() -> locks.lock(new LockConfiguration(
        Instant.now(), "outbox-relay", Duration.ofMinutes(2), Duration.ZERO)), Optional::isPresent).orElseThrow();
    KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    when(kafka.send(any(ProducerRecord.class))).thenAnswer(call -> {
      ProducerRecord<String, String> message = call.getArgument(0);
      if (!message.key().startsWith(shop.id().toString())) {
        return CompletableFuture.completedFuture(null); // left behind by other tests
      }
      if (message.key().endsWith(":" + failing)) {
        return CompletableFuture.failedFuture(new IllegalStateException("broker down"));
      }
      sent.add(message.key().split(":")[1] + "=" + json.readTree(message.value()).at("/data/n").asInt());
      return CompletableFuture.completedFuture(null);
    });
    relay = new OutboxRelay(db, kafka, json, Clock.systemUTC());
  }

  @AfterEach
  void unlock() {
    lock.unlock();
  }

  private void insert(String aggregate, int n) {
    db.jdbc().sql("""
        INSERT INTO outbox_events (tenant_id, topic, aggregate_id, event_type, payload)
        VALUES (?, 'shop.orders.v1', ?, 'X', jsonb_build_object('n', ?::int))""")
        .params(shop.id().value(), aggregate, n).update();
  }

  private long pending() {
    return db.jdbc().sql("SELECT count(*) FROM outbox_events WHERE tenant_id = ? AND published_at IS NULL")
        .param(shop.id().value()).query(Long.class).single();
  }

  @Test
  void aFailingAggregateHoldsBackOnlyItselfAndKeepsItsOrder() {
    insert("a", 1);
    insert("b", 1);
    insert("a", 2);
    insert("b", 2);
    failing = "a";

    relay.drain();
    relay.drain(); // the failed round ended early
    assertThat(sent).containsExactly("b=1", "b=2");
    assertThat(pending()).isEqualTo(2);
    assertThat(db.jdbc().sql("SELECT attempts || ' ' || last_error FROM outbox_events WHERE tenant_id = ? AND attempts > 0")
        .param(shop.id().value()).query(String.class).list()).singleElement().asString().startsWith("1 ").contains("broker down");
    assertThat(meters.get("outbox.pending").gauge().value()).isGreaterThanOrEqualTo(2);
    assertThat(meters.get("outbox.oldest.pending.age").gauge().value()).isNotNegative();

    failing = "none";
    db.jdbc().sql("UPDATE outbox_events SET next_try_at = now() WHERE tenant_id = ?").param(shop.id().value()).update();
    relay.drain();
    assertThat(sent).containsExactly("b=1", "b=2", "a=1", "a=2");
    assertThat(pending()).isZero();
  }

  @Test
  void housekeepingRemovesOnlyWhatIsNoLongerNeeded() {
    insert("old", 1);
    insert("waiting", 1);
    db.jdbc().sql("UPDATE outbox_events SET published_at = now() - interval '8 days' WHERE tenant_id = ? AND aggregate_id = 'old'")
        .param(shop.id().value()).update();
    db.jdbc().sql("UPDATE outbox_events SET created_at = now() - interval '8 days' WHERE tenant_id = ? AND aggregate_id = 'waiting'")
        .param(shop.id().value()).update();
    for (int days : new int[] {31, 36}) {
      db.jdbc().sql("""
          INSERT INTO processed_events (tenant_id, consumer_group, event_id, processed_at)
          VALUES (?, 'g', ?, now() - make_interval(days => ?))""")
          .params(shop.id().value(), UUID.randomUUID(), days).update();
    }

    housekeeping.purge();

    assertThat(db.jdbc().sql("SELECT aggregate_id FROM outbox_events WHERE tenant_id = ?")
        .param(shop.id().value()).query(String.class).list()).containsExactly("waiting");
    assertThat(db.jdbc().sql("SELECT count(*) FROM processed_events WHERE tenant_id = ?")
        .param(shop.id().value()).query(Long.class).single()).isOne();
  }
}
