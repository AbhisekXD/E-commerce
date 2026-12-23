package com.shop.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;

class LiveStreamsTest {

  private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
  private final LiveHub hub = mock(LiveHub.class);
  private final Sinks.Many<LiveEvent> channel = Sinks.many().multicast().directBestEffort();
  private final ConnectionLimiter limiter = new ConnectionLimiter(Fixtures.properties(3, 10), metrics);
  private final LiveStreams streams = new LiveStreams(hub, limiter, Fixtures.properties(3, 10), metrics);

  @Test
  void greetsRelaysMatchingEventsAndSendsHeartbeats() {
    when(hub.channel("c")).thenReturn(channel.asFlux());
    StepVerifier.withVirtualTime(this::open)
        .expectNextMatches(comment("connected"))
        .then(() -> {
          emit("order", "{1}");
          emit("stock", "{2}");
        })
        .assertNext(sse -> {
          assertThat(sse.event()).isEqualTo("update");
          assertThat(sse.data()).isEqualTo("{2}");
        })
        .thenAwait(Duration.ofSeconds(20))
        .expectNextMatches(comment("ping"))
        .then(() -> assertThat(limiter.open()).isEqualTo(1))
        .thenCancel()
        .verify(Duration.ofSeconds(5));
    assertThat(limiter.open()).isZero();
  }

  @Test
  void closesAfterTheMaximumDurationDespiteHeartbeats() {
    when(hub.channel("c")).thenReturn(channel.asFlux());
    StepVerifier.withVirtualTime(this::open)
        .thenAwait(Duration.ofMinutes(30))
        .thenConsumeWhile(sse -> true)
        .expectComplete()
        .verify(Duration.ofSeconds(5));
    assertThat(limiter.open()).isZero();
  }

  @Test
  void slowBrowserLosesTheOldestMessagesOnly() {
    when(hub.channel("c")).thenReturn(channel.asFlux());
    // Demand of one: "connected" is delivered, everything after it has to wait.
    StepVerifier.create(open(), 1)
        .expectNextCount(1)
        .then(() -> {
          for (int i = 0; i < 400; i++) {
            emit("stock", "{" + i + "}");
          }
        })
        .then(() -> assertThat(metrics.get("live.messages.dropped").counter().count()).isPositive())
        .thenRequest(Long.MAX_VALUE)
        .thenConsumeWhile(sse -> !"{399}".equals(sse.data()))
        .assertNext(sse -> assertThat(sse.data()).isEqualTo("{399}"))
        .thenCancel()
        .verify(Duration.ofSeconds(5));
  }

  @Test
  void endsWhenRedisFailsAndWhenThePodStops() {
    when(hub.channel("c")).thenReturn(Flux.error(new IllegalStateException("redis down")));
    StepVerifier.create(open()).expectNextCount(1).expectComplete().verify(Duration.ofSeconds(5));

    when(hub.channel("c")).thenReturn(Flux.never());
    StepVerifier.create(open()).expectNextCount(1).then(streams::closeAll).expectComplete()
        .verify(Duration.ofSeconds(5));
    assertThat(limiter.open()).isZero();
  }

  @Test
  void refusesOverTheLimitBeforeSendingAnything() {
    when(hub.channel("c")).thenReturn(Flux.never());
    open().subscribe();
    open().subscribe();
    StepVerifier.create(open()).expectError(TooManyConnectionsException.class).verify(Duration.ofSeconds(5));
  }

  private Flux<ServerSentEvent<String>> open() {
    return streams.open("c", "stock", "ip:1", 2);
  }

  private void emit(String type, String json) {
    channel.tryEmitNext(new LiveEvent(type, json));
  }

  private static Predicate<ServerSentEvent<String>> comment(String text) {
    return sse -> text.equals(sse.comment());
  }
}
