package com.shop.customer.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.common.exception.BusinessException;
import com.shop.common.tenant.TenantId;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class KeycloakShopMembershipTest {

  private final TenantId shop = new TenantId(UUID.randomUUID());
  private final String user = UUID.randomUUID().toString();
  private final AtomicReference<String> saved = new AtomicReference<>();
  private String attributes = "";
  private HttpServer server;
  private KeycloakShopMembership membership;

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    server.createContext("/", exchange -> {
      String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
      if ("PUT".equals(exchange.getRequestMethod())) {
        saved.set(body);
        exchange.sendResponseHeaders(204, -1);
      } else {
        String json = exchange.getRequestURI().getPath().endsWith("/token")
            ? "{\"access_token\":\"t\"}" : "{\"username\":\"u\",\"email\":\"u@shop.test\"" + attributes + "}";
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, json.length());
        exchange.getResponseBody().write(json.getBytes(StandardCharsets.UTF_8));
      }
      exchange.close();
    });
    server.start();
    membership = new KeycloakShopMembership(new KeycloakShopMembership.KeycloakAdminProperties(
        "http://localhost:" + server.getAddress().getPort(), "shop", "cli", "s"), RestClient.builder());
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void addsTheShopAndKeepsTheRestOfTheProfile() {
    membership.join(user, shop);
    assertThat(saved.get()).contains("\"tenant\":[\"" + shop + "\"]").contains("\"email\":\"u@shop.test\"");
  }

  @Test
  void joiningTheSameShopAgainChangesNothing() {
    attributes = ",\"attributes\":{\"tenant\":[\"" + shop + "\"]}";
    membership.join(user, shop);
    assertThat(saved.get()).isNull();
  }

  @Test
  void aUserCannotMoveToAnotherShop() {
    attributes = ",\"attributes\":{\"tenant\":[\"" + UUID.randomUUID() + "\"]}";
    assertThatThrownBy(() -> membership.join(user, shop)).isInstanceOf(BusinessException.class);
    assertThat(saved.get()).isNull();
  }
}
