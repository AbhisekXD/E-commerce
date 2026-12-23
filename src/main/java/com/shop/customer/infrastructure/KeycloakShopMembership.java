package com.shop.customer.infrastructure;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.shop.common.exception.BusinessException;
import com.shop.common.tenant.TenantId;
import com.shop.customer.application.ShopMembership;
import java.time.Duration;
import java.util.UUID;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

@Component
@EnableConfigurationProperties(KeycloakShopMembership.KeycloakAdminProperties.class)
class KeycloakShopMembership implements ShopMembership {

  @ConfigurationProperties(prefix = "app.keycloak")
  record KeycloakAdminProperties(String baseUrl, String realm, String clientId, String clientSecret) {}

  private final KeycloakAdminProperties props;
  private final RestClient http;

  KeycloakShopMembership(KeycloakAdminProperties props, RestClient.Builder builder) {
    this.props = props;
    var factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(Duration.ofSeconds(2));
    factory.setReadTimeout(Duration.ofSeconds(5));
    this.http = builder.clone().baseUrl(props.baseUrl()).requestFactory(factory).build();
  }

  @Override
  public void join(String subject, TenantId tenant) {
    UUID userId = UUID.fromString(subject);
    String token = serviceToken();
    var user = http.get().uri("/admin/realms/{realm}/users/{id}", props.realm(), userId)
        .headers(h -> h.setBearerAuth(token)).retrieve().body(ObjectNode.class);
    if (user == null) {
      throw new BusinessException("Unknown user");
    }
    String current = user.path("attributes").path("tenant").path(0).asText("");
    if (current.equals(tenant.toString())) {
      return;
    }
    if (!current.isEmpty()) {
      throw new BusinessException("This account belongs to another shop");
    }
    user.withObjectProperty("attributes").putArray("tenant").add(tenant.toString());
    http.put().uri("/admin/realms/{realm}/users/{id}", props.realm(), userId)
        .headers(h -> h.setBearerAuth(token)).contentType(MediaType.APPLICATION_JSON).body(user)
        .retrieve().toBodilessEntity();
  }

  private String serviceToken() {
    var form = new LinkedMultiValueMap<String, String>();
    form.add("grant_type", "client_credentials");
    form.add("client_id", props.clientId());
    form.add("client_secret", props.clientSecret());
    JsonNode body = http.post().uri("/realms/{realm}/protocol/openid-connect/token", props.realm())
        .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(JsonNode.class);
    if (body == null || !body.hasNonNull("access_token")) {
      throw new IllegalStateException("Identity provider returned no service token");
    }
    return body.get("access_token").asText();
  }
}
