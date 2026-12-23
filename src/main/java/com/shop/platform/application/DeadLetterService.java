package com.shop.platform.application;

import com.shop.common.exception.NotFoundException;
import com.shop.common.messaging.EventHeaders;
import com.shop.common.messaging.Topics;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

/** Sends given-up messages back to their topic once the cause is fixed. */
@Service
@RequiredArgsConstructor
public class DeadLetterService {

  private static final String GROUP = "dlt-replay";
  private static final Duration POLL = Duration.ofSeconds(1);
  private static final int MAX_POLLS = 50;

  private final ConsumerFactory<String, String> consumers;
  private final KafkaTemplate<String, String> kafka;

  /**
   * Replays everything not replayed before, up to a limit per call. Consumers that already handled an
   * event skip it by its id, so only those that failed do the work.
   */
  public int replay(String topic) {
    if (Topics.ALL.stream().noneMatch(t -> t.name().equals(topic))) {
      throw new NotFoundException("Topic", topic);
    }
    int replayed = 0;
    try (Consumer<String, String> consumer = consumers.createConsumer(GROUP, "")) {
      String deadLetters = topic + Topics.DLT_SUFFIX;
      consumer.assign(consumer.partitionsFor(deadLetters).stream()
          .map(p -> new TopicPartition(deadLetters, p.partition())).toList());
      for (int i = 0; i < MAX_POLLS; i++) {
        var messages = consumer.poll(POLL);
        if (messages.isEmpty()) {
          break;
        }
        List<CompletableFuture<?>> sends = new ArrayList<>();
        messages.forEach(m -> sends.add(kafka.send(copy(topic, m))));
        CompletableFuture.allOf(sends.toArray(CompletableFuture[]::new)).join();
        consumer.commitSync();
        replayed += messages.count();
      }
    }
    return replayed;
  }

  /** Only our own headers: the ones describing the old failure would be misleading. */
  private static ProducerRecord<String, String> copy(String topic, ConsumerRecord<String, String> dead) {
    var message = new ProducerRecord<>(topic, dead.key(), dead.value());
    for (String name : List.of(EventHeaders.EVENT_ID, EventHeaders.EVENT_TYPE, EventHeaders.TENANT_ID)) {
      var header = dead.headers().lastHeader(name);
      if (header != null) {
        message.headers().add(header);
      }
    }
    return message;
  }
}
