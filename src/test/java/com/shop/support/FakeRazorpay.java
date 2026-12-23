package com.shop.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Speaks the few Razorpay endpoints the shop uses, over real HTTP. */
public final class FakeRazorpay implements AutoCloseable {

  public final List<String> logins = new CopyOnWriteArrayList<>();
  public final List<JsonNode> orders = new CopyOnWriteArrayList<>();
  public final List<String> refunds = new CopyOnWriteArrayList<>();
  /** Order reference to the JSON of its payments. */
  public final Map<String, String> payments = new ConcurrentHashMap<>();
  public volatile boolean down;

  private final ObjectMapper json = new ObjectMapper();
  private final AtomicInteger ids = new AtomicInteger();
  private final HttpServer server;

  public FakeRazorpay() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
    server.createContext("/v1/", this::handle);
    server.start();
  }

  public String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  public static String sign(String body, String secret) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  public static String payment(String id, String orderRef, String status, long amount, String currency) {
    return "{\"id\":\"%s\",\"order_id\":\"%s\",\"status\":\"%s\",\"amount\":%d,\"currency\":\"%s\"}"
        .formatted(id, orderRef, status, amount, currency);
  }

  public static String webhook(String event, String payment) {
    return "{\"event\":\"%s\",\"payload\":{\"payment\":{\"entity\":%s}}}".formatted(event, payment);
  }

  private void handle(HttpExchange exchange) throws IOException {
    logins.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
    String path = exchange.getRequestURI().getPath();
    String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    String answer;
    if (path.equals("/v1/orders")) {
      orders.add(json.readTree(request));
      answer = "{\"id\":\"order_%s_%d\"}".formatted(Long.toHexString(System.nanoTime()), ids.incrementAndGet());
    } else if (path.endsWith("/refund")) {
      refunds.add(path.split("/")[3] + ":" + json.readTree(request).path("amount").asLong());
      answer = "{\"id\":\"rfnd_1\"}";
    } else if (path.startsWith("/v1/payments/")) {
      String id = path.split("/")[3];
      long returned = refunds.stream().filter(r -> r.startsWith(id + ":")).mapToLong(r -> Long.parseLong(r.split(":")[1])).sum();
      answer = "{\"id\":\"%s\",\"amount_refunded\":%d}".formatted(id, returned);
    } else {
      answer = "{\"items\":[%s]}".formatted(payments.getOrDefault(path.split("/")[3], ""));
    }
    byte[] body = answer.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    exchange.sendResponseHeaders(down ? 500 : 200, body.length);
    try (var out = exchange.getResponseBody()) {
      out.write(body);
    }
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
