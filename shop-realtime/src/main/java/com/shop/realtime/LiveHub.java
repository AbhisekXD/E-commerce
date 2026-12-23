package com.shop.realtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.ReactiveSubscription.Message;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.ReactiveRedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** One Redis subscription per channel, shared by every browser that listens to it. */
@Slf4j
@Component
@RequiredArgsConstructor
class LiveHub {

  /** Keeps the subscription for a moment, so a page reload does not unsubscribe and subscribe again. */
  static final Duration GRACE = Duration.ofSeconds(5);

  private final ReactiveRedisMessageListenerContainer redis;
  private final ObjectMapper json;
  private final ConcurrentMap<String, Flux<LiveEvent>> shared = new ConcurrentHashMap<>();

  /**
   * Hot stream of one channel. Subscribers must never hold back demand, or one slow browser would
   * stall the others; {@link LiveStreams} puts a bounded buffer on each of them.
   */
  Flux<LiveEvent> channel(String name) {
    return shared.computeIfAbsent(name, this::open);
  }

  int openChannels() {
    return shared.size();
  }

  private Flux<LiveEvent> open(String name) {
    return redis.receive(ChannelTopic.of(name))
        .map(Message::getMessage)
        .concatMap(this::parse)
        .doFinally(signal -> shared.remove(name))
        .publish()
        .refCount(1, GRACE);
  }

  private Mono<LiveEvent> parse(String message) {
    try {
      JsonNode type = json.readTree(message).path("type");
      if (type.isTextual()) {
        return Mono.just(new LiveEvent(type.textValue(), message));
      }
    } catch (JsonProcessingException e) {
      log.debug("Live message is not JSON", e);
    }
    log.warn("Ignored a live message without a type");
    return Mono.empty();
  }
}
