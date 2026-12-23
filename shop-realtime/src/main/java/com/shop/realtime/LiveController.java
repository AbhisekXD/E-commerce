package com.shop.realtime;

import jakarta.validation.constraints.Positive;
import java.net.InetSocketAddress;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@Slf4j
@RestController
@RequestMapping(value = "/live", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
@RequiredArgsConstructor
class LiveController {

  private final LiveStreams streams;
  private final TicketVerifier tickets;
  private final LiveProperties properties;

  /** Stock status of a product. Public, like the product page itself. */
  @GetMapping("/products/{productId}")
  ResponseEntity<Flux<ServerSentEvent<String>>> product(
      @PathVariable @Positive long productId, @RequestParam UUID tenant, ServerHttpRequest request) {
    return sse(streams.open(LiveChannels.product(tenant, productId), "stock",
        "ip:" + address(request), properties.maxConnectionsPerIp()));
  }

  @GetMapping("/me/orders")
  ResponseEntity<Flux<ServerSentEvent<String>>> orders(
      @CookieValue(name = "live_ticket", required = false) String ticket) {
    return mine(ticket, "order");
  }

  @GetMapping("/me/notifications")
  ResponseEntity<Flux<ServerSentEvent<String>>> notifications(
      @CookieValue(name = "live_ticket", required = false) String ticket) {
    return mine(ticket, "notification");
  }

  private ResponseEntity<Flux<ServerSentEvent<String>>> mine(String token, String type) {
    if (token == null) {
      throw new InvalidTicketException("no ticket");
    }
    TicketVerifier.Ticket ticket = tickets.verify(token);
    String channel = LiveChannels.user(ticket.tenantId(), ticket.subject());
    return sse(streams.open(channel, type, channel, properties.maxConnectionsPerUser()));
  }

  private static ResponseEntity<Flux<ServerSentEvent<String>>> sse(Flux<ServerSentEvent<String>> body) {
    return ResponseEntity.ok()
        .header(HttpHeaders.CACHE_CONTROL, "no-store, no-transform")
        .header("X-Accel-Buffering", "no")
        .body(body);
  }

  /** The real client address only when the proxy headers are trusted, see application.yml. */
  private static String address(ServerHttpRequest request) {
    InetSocketAddress remote = request.getRemoteAddress();
    return remote == null ? "unknown" : remote.getHostString();
  }

  @ExceptionHandler
  ResponseEntity<Void> badTicket(InvalidTicketException e) {
    log.debug("Live ticket refused: {}", e.getMessage());
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
  }

  @ExceptionHandler
  ResponseEntity<Void> tooMany(TooManyConnectionsException e) {
    return ResponseEntity.status(e.getStatus()).header(HttpHeaders.RETRY_AFTER, "30").build();
  }
}
