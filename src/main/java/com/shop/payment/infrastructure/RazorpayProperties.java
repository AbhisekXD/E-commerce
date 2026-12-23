package com.shop.payment.infrastructure;

import java.util.Map;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Platform-wide credentials, and {@code shops} for shops that bring their own account, keyed by slug. */
@ConfigurationProperties(prefix = "app.payments.razorpay")
record RazorpayProperties(@DefaultValue("https://api.razorpay.com") String baseUrl, String keyId, String keySecret,
    String webhookSecret, Map<String, Credentials> shops) {

  record Credentials(String keyId, String keySecret, String webhookSecret) {

    boolean complete() {
      return present(keyId) && present(keySecret) && present(webhookSecret);
    }

    @Override
    public String toString() {
      return "Credentials[hidden]";
    }

    private static boolean present(String value) {
      return value != null && !value.isBlank();
    }
  }

  /** A shop's own entry is used even when incomplete, so its money never lands in another account. */
  Optional<Credentials> forShop(String slug) {
    var fallback = new Credentials(keyId, keySecret, webhookSecret);
    var chosen = shops == null ? fallback : shops.getOrDefault(slug, fallback);
    return Optional.of(chosen).filter(Credentials::complete);
  }

  @Override
  public String toString() {
    return "RazorpayProperties[baseUrl=%s, credentials hidden]".formatted(baseUrl);
  }
}
