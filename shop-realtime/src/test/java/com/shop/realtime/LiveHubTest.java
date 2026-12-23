package com.shop.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.ReactiveSubscription.ChannelMessage;
import org.springframework.data.redis.connection.ReactiveSubscription.Message;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.ReactiveRedisMessageListenerContainer;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.test.publisher.TestPublisher;
import reactor.test.scheduler.VirtualTimeScheduler;

class LiveHubTest {

  private final TestPublisher<Message<String, String>> source = TestPublisher.create();
  private final AtomicInteger subscriptions = new AtomicInteger();
  private VirtualTimeScheduler time;
  private LiveHub hub;

  @BeforeEach
  void setUp() {
    time = VirtualTimeScheduler.getOrSet();
    ReactiveRedisMessageListenerContainer redis = mock(ReactiveRedisMessageListenerContainer.class);
    Flux<Message<String, String>> counted = source.flux().doOnSubscribe(s -> subscriptions.incrementAndGet());
    when(redis.receive(any(ChannelTopic[].class))).thenReturn(counted);
    hub = new LiveHub(redis, new ObjectMapper());
  }

  @AfterEach
  void tearDown() {
    VirtualTimeScheduler.reset();
  }

  @Test
  void sharesOneSubscriptionAndIgnoresMalformedMessages() {
    List<LiveEvent> first = new ArrayList<>();
    List<LiveEvent> second = new ArrayList<>();
    hub.channel("c").subscribe(first::add);
    hub.channel("c").subscribe(second::add);

    publish("not json");
    publish("{\"id\":\"1\"}");
    publish("{\"type\":\"stock\",\"id\":\"7\"}");

    assertThat(subscriptions).hasValue(1);
    assertThat(first).containsExactly(new LiveEvent("stock", "{\"type\":\"stock\",\"id\":\"7\"}")).isEqualTo(second);
  }

  @Test
  void unsubscribesShortlyAfterTheLastListenerLeaves() {
    Disposable listener = hub.channel("c").subscribe();
    listener.dispose();
    time.advanceTimeBy(Duration.ofSeconds(1));
    source.assertNotCancelled();

    time.advanceTimeBy(LiveHub.GRACE);
    source.assertCancelled();
    assertThat(hub.openChannels()).isZero();
  }

  private void publish(String message) {
    source.next(new ChannelMessage<>("c", message));
  }
}
