package com.shop.payment.infrastructure;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.common.exception.BusinessException;
import com.shop.common.tenant.TenantContext;
import com.shop.payment.application.GatewayEvent;
import com.shop.payment.application.GatewayEvent.Status;
import com.shop.payment.application.port.InvalidSignatureException;
import com.shop.payment.application.port.PaymentGateway;
import com.shop.payment.application.port.PaymentGatewayException;
import com.shop.payment.domain.PaymentMethod;
import com.shop.payment.infrastructure.RazorpayProperties.Credentials;
import com.shop.tenant.application.TenantDirectory;
import com.shop.tenant.domain.Tenant;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Razorpay Orders API. Runs on the caller's virtual thread; timeouts bound how long that can take. */
@Component
@EnableConfigurationProperties(RazorpayProperties.class)
class RazorpayGateway implements PaymentGateway {

  private final RazorpayProperties properties;
  private final TenantDirectory shops;
  private final ObjectMapper json;
  private final RestClient http;
  private final CircuitBreaker breaker = CircuitBreaker.of("razorpay",
      CircuitBreakerConfig.custom()
          .slidingWindowSize(20).minimumNumberOfCalls(10).failureRateThreshold(50)
          .waitDurationInOpenState(Duration.ofSeconds(30))
          .ignoreExceptions(HttpClientErrorException.class) // our request was wrong, the service is up
          .build());

  RazorpayGateway(RazorpayProperties properties, TenantDirectory shops, ObjectMapper json, RestClient.Builder builder) {
    this.properties = properties;
    this.shops = shops;
    this.json = json;
    var factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(Duration.ofSeconds(3));
    factory.setReadTimeout(Duration.ofSeconds(10));
    this.http = builder.clone().baseUrl(properties.baseUrl()).requestFactory(factory).build();
  }

  @Override
  public PaymentMethod method() {
    return PaymentMethod.RAZORPAY;
  }

  @Override
  public boolean available() {
    return credentials().isPresent();
  }

  @Override
  public String publicKey() {
    return required().keyId();
  }

  @Override
  public String createOrder(Long paymentId, long amountMinor, String currency) {
    JsonNode order = call(client -> client.post().uri("/v1/orders").headers(this::login)
        .contentType(MediaType.APPLICATION_JSON)
        .body(Map.of("amount", amountMinor, "currency", currency, "receipt", "payment-" + paymentId,
            "payment_capture", true))
        .retrieve().body(JsonNode.class));
    if (!order.path("id").isTextual()) {
      throw new PaymentGatewayException("The payment provider sent an unusable answer", null);
    }
    return order.path("id").asText();
  }

  @Override
  public Optional<GatewayEvent> verifyWebhook(byte[] rawBody, String signature) {
    byte[] expected = HexFormat.of().formatHex(hmac(rawBody, required().webhookSecret())).getBytes(StandardCharsets.UTF_8);
    if (signature == null || !MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.UTF_8))) {
      throw new InvalidSignatureException();
    }
    JsonNode body;
    try {
      body = json.readTree(rawBody);
    } catch (IOException e) {
      throw new BusinessException("Unreadable webhook body");
    }
    JsonNode payment = body.path("payload").path("payment").path("entity");
    return switch (body.path("event").asText()) {
      case "payment.captured" -> Optional.of(event(payment, Status.CAPTURED));
      case "payment.failed" -> Optional.of(event(payment, Status.FAILED));
      default -> Optional.empty();
    };
  }

  @Override
  public List<GatewayEvent> findCaptured(String gatewayRef) {
    JsonNode found = call(client -> client.get().uri("/v1/orders/{id}/payments", gatewayRef).headers(this::login)
        .retrieve().body(JsonNode.class));
    var captured = new ArrayList<GatewayEvent>();
    for (JsonNode payment : found.path("items")) {
      if ("captured".equals(payment.path("status").asText())) {
        captured.add(event(payment, Status.CAPTURED));
      }
    }
    return captured;
  }

  @Override
  public void refund(String paymentId, long amountMinor) {
    JsonNode payment = call(client -> client.get().uri("/v1/payments/{id}", paymentId).headers(this::login)
        .retrieve().body(JsonNode.class));
    long open = amountMinor - payment.path("amount_refunded").asLong();
    if (open <= 0) {
      return; // an earlier attempt succeeded but its answer was lost
    }
    call(client -> client.post().uri("/v1/payments/{id}/refund", paymentId).headers(this::login)
        .contentType(MediaType.APPLICATION_JSON).body(Map.of("amount", open)).retrieve().body(JsonNode.class));
  }

  /** The id is the same for a webhook and for polling, so the two never count as separate events. */
  private static GatewayEvent event(JsonNode payment, Status status) {
    String paymentId = payment.path("id").asText();
    return new GatewayEvent("payment.%s:%s".formatted(status.name().toLowerCase(Locale.ROOT), paymentId),
        payment.path("order_id").asText(), paymentId, status, payment.path("amount").asLong(),
        payment.path("currency").asText(), payment.path("error_code").asText("PAYMENT_FAILED"));
  }

  private JsonNode call(Function<RestClient, JsonNode> request) {
    try {
      JsonNode answer = breaker.executeSupplier(() -> request.apply(http));
      if (answer == null) {
        throw new PaymentGatewayException("The payment provider sent no answer", null);
      }
      return answer;
    } catch (CallNotPermittedException | RestClientException e) {
      throw new PaymentGatewayException("The payment provider is not reachable, please try again", e);
    }
  }

  private void login(HttpHeaders headers) {
    Credentials c = required();
    headers.setBasicAuth(c.keyId(), c.keySecret());
  }

  private Credentials required() {
    return credentials().orElseThrow(() -> new BusinessException("Online payment is not set up for this shop"));
  }

  private Optional<Credentials> credentials() {
    return shops.findById(TenantContext.require()).map(Tenant::slug).flatMap(properties::forShop);
  }

  private static byte[] hmac(byte[] body, String secret) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return mac.doFinal(body);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }
}
