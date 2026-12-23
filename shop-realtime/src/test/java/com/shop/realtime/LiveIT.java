package com.shop.realtime;

import static com.shop.realtime.Fixtures.OTHER_TENANT;
import static com.shop.realtime.Fixtures.TENANT;
import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.GenericContainer;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

@AutoConfigureObservability
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class LiveIT {

  private static final ParameterizedTypeReference<ServerSentEvent<String>> EVENT =
      new ParameterizedTypeReference<>() {};
  private static final String REDIS_PASSWORD = UUID.randomUUID().toString();
  private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine")
      .withCommand("redis-server", "--requirepass", REDIS_PASSWORD).withExposedPorts(6379);

  static {
    REDIS.start();
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.data.redis.host", REDIS::getHost);
    registry.add("spring.data.redis.port", REDIS::getFirstMappedPort);
    registry.add("spring.data.redis.password", () -> REDIS_PASSWORD);
    registry.add("app.live.ticket-secret", () -> Fixtures.SECRET);
    registry.add("app.live.max-connections-per-ip", () -> 3);
  }

  @LocalServerPort private int port;
  @Autowired private ReactiveStringRedisTemplate redis;
  @Autowired private ConnectionLimiter limiter;
  private WebTestClient web;

  @BeforeEach
  void setUp() {
    web = WebTestClient.bindToServer().baseUrl("http://localhost:" + port)
        .responseTimeout(Duration.ofSeconds(15)).build();
  }

  @Test
  void productStreamGetsOnlyStockOfItsOwnShop() {
    List<ServerSentEvent<String>> received = receive(
        web.get().uri("/live/products/42?tenant=" + TENANT),
        new Publication(LiveChannels.product(OTHER_TENANT, 42), message("stock", "other-shop")),
        new Publication(LiveChannels.product(TENANT, 42), message("order", "wrong-type")),
        new Publication(LiveChannels.product(TENANT, 42), message("stock", "right")));

    assertThat(received.getFirst().comment()).isEqualTo("connected");
    assertThat(received.getFirst().retry()).isEqualTo(Duration.ofSeconds(3));
    assertThat(received.getLast().event()).isEqualTo("update");
    assertThat(received).extracting(ServerSentEvent::data).containsOnly(null, message("stock", "right"));
  }

  @Test
  void personalStreamsFollowTheTicketAndTheirType() {
    String mine = LiveChannels.user(TENANT, "user-1");
    Publication[] everything = {
      new Publication(LiveChannels.user(TENANT, "user-2"), message("order", "not-mine")),
      new Publication(LiveChannels.user(OTHER_TENANT, "user-1"), message("order", "other-shop")),
      new Publication(mine, message("order", "o")),
      new Publication(mine, message("notification", "n"))
    };
    assertThat(receive(web.get().uri("/live/me/orders").cookie("live_ticket", ticket()), everything))
        .extracting(ServerSentEvent::data).containsOnly(null, message("order", "o"));
    assertThat(receive(web.get().uri("/live/me/notifications").cookie("live_ticket", ticket()), everything))
        .extracting(ServerSentEvent::data).containsOnly(null, message("notification", "n"));
  }

  @Test
  void refusesMissingAndForgedTickets() {
    web.get().uri("/live/me/orders").exchange().expectStatus().isUnauthorized();
    web.get().uri("/live/me/notifications").cookie("live_ticket", ticket() + "x").exchange()
        .expectStatus().isUnauthorized();
  }

  @Test
  void refusesBadProductRequests() {
    web.get().uri("/live/products/42").exchange().expectStatus().isBadRequest();
    web.get().uri("/live/products/42?tenant=shop-a").exchange().expectStatus().isBadRequest();
    web.get().uri("/live/products/0?tenant=" + TENANT).exchange().expectStatus().isBadRequest();
  }

  @Test
  void allowsShopOriginsWithCookiesAndNoOthers() {
    web.get().uri("/live/products/1?tenant=" + TENANT).header("Origin", "http://shop-a.localhost:3000").exchange()
        .expectStatus().isOk()
        .expectHeader().valueEquals("Access-Control-Allow-Origin", "http://shop-a.localhost:3000")
        .expectHeader().valueEquals("Access-Control-Allow-Credentials", "true")
        .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM)
        .expectHeader().valueEquals("Cache-Control", "no-store, no-transform")
        .returnResult(EVENT).getResponseBody().blockFirst(Duration.ofSeconds(5));
    web.get().uri("/live/products/1?tenant=" + TENANT).header("Origin", "http://evil.example").exchange()
        .expectStatus().isForbidden();
    awaitNoConnections();
  }

  @Test
  void refusesTooManyConnectionsFromOneAddressAndFreesThemOnDisconnect() {
    awaitNoConnections();
    List<Disposable> open = Flux.range(1, 3).map(i -> web.get().uri("/live/products/9?tenant=" + TENANT).exchange()
        .expectStatus().isOk().returnResult(String.class).getResponseBody().subscribe()).collectList().block();

    web.get().uri("/live/products/9?tenant=" + TENANT).exchange()
        .expectStatus().isEqualTo(429).expectHeader().valueEquals("Retry-After", "30");

    open.forEach(Disposable::dispose);
    awaitNoConnections();
  }

  @Test
  void isReadyAndExposesMetrics() {
    web.get().uri("/actuator/health/readiness").exchange().expectStatus().isOk();
    web.get().uri("/actuator/prometheus").exchange().expectStatus().isOk()
        .expectBody(String.class).value(body -> assertThat(body).contains("live_connections"));
  }

  private record Publication(String channel, String message) {}

  /** Publishes until two events have arrived, since the Redis subscription starts a moment after the stream. */
  private List<ServerSentEvent<String>> receive(WebTestClient.RequestHeadersSpec<?> request, Publication... all) {
    Flux<ServerSentEvent<String>> body = request.exchange().expectStatus().isOk()
        .returnResult(EVENT).getResponseBody();
    Disposable publisher = Flux.interval(Duration.ofMillis(50)).onBackpressureDrop()
        .concatMap(tick -> Flux.fromArray(all).concatMap(p -> redis.convertAndSend(p.channel(), p.message())))
        .subscribe();
    try {
      List<ServerSentEvent<String>> events = body.take(3).collectList().block(Duration.ofSeconds(10));
      assertThat(events).hasSize(3);
      return events;
    } finally {
      publisher.dispose();
      awaitNoConnections();
    }
  }

  private void awaitNoConnections() {
    org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(5)).until(() -> limiter.open() == 0);
  }

  private static String message(String type, String id) {
    return "{\"type\":\"" + type + "\",\"id\":\"" + id + "\",\"data\":{},\"version\":1}";
  }

  private static String ticket() {
    JWTClaimsSet claims = Fixtures.claims(Instant.now()).build();
    return Fixtures.sign(claims);
  }
}
