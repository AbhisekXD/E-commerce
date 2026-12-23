package com.shop.realtime;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import reactor.core.publisher.BufferOverflowStrategy;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/** Turns a channel into the SSE stream of one browser. */
@Slf4j
@Component
class LiveStreams {

  private static final Duration RECONNECT = Duration.ofSeconds(3);

  private final LiveHub hub;
  private final ConnectionLimiter limiter;
  private final LiveProperties properties;
  private final Counter dropped;
  private final Sinks.Empty<Void> shutdown = Sinks.empty();

  LiveStreams(LiveHub hub, ConnectionLimiter limiter, LiveProperties properties, MeterRegistry metrics) {
    this.hub = hub;
    this.limiter = limiter;
    this.properties = properties;
    this.dropped = metrics.counter("live.messages.dropped");
  }

  /**
   * Fails with {@link TooManyConnectionsException} before anything is sent when a limit is reached.
   *
   * @param limitKey who the connection counts against
   */
  Flux<ServerSentEvent<String>> open(String channel, String type, String limitKey, int maxForKey) {
    return Flux.using(
        () -> limiter.acquire(limitKey, maxForKey),
        lease -> stream(hub.channel(channel).filter(event -> event.type().equals(type))),
        ConnectionLimiter.Lease::close);
  }

  private Flux<ServerSentEvent<String>> stream(Flux<LiveEvent> source) {
    Flux<ServerSentEvent<String>> events = source
        .onBackpressureBuffer(properties.bufferSize(), lost -> dropped.increment(), BufferOverflowStrategy.DROP_OLDEST)
        .map(event -> ServerSentEvent.builder(event.json()).event("update").build());
    Flux<ServerSentEvent<String>> heartbeat = Flux.interval(properties.heartbeat())
        .onBackpressureDrop()
        .map(tick -> ServerSentEvent.<String>builder().comment("ping").build());
    // Sent at once, so the browser and every proxy see an open stream before the first event.
    ServerSentEvent<String> hello = ServerSentEvent.<String>builder().retry(RECONNECT).comment("connected").build();

    return Flux.merge(events, heartbeat)
        .startWith(hello)
        .take(streamDuration())
        .takeUntilOther(shutdown.asMono())
        .onErrorResume(e -> {
          // Closing makes the browser reconnect and reload its state; a silent stream would look alive.
          log.warn("Live stream closed: {}", e.toString());
          return Flux.empty();
        });
  }

  /** Up to 10% shorter at random, so browsers that connected together do not all return together. */
  private Duration streamDuration() {
    long max = properties.maxStreamDuration().toMillis();
    return Duration.ofMillis(max - ThreadLocalRandom.current().nextLong(max / 10 + 1));
  }

  /** Open streams never end by themselves and would hold up a graceful shutdown. */
  @EventListener(ContextClosedEvent.class)
  void closeAll() {
    shutdown.tryEmitEmpty();
  }
}
