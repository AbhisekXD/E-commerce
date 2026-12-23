package com.shop.payment.application.port;

import com.shop.payment.application.GatewayEvent;
import com.shop.payment.domain.PaymentMethod;
import java.util.List;
import java.util.Optional;

/**
 * Strategy for one payment method. Adding a method means adding one implementation. Every call uses
 * the current shop's credentials and must be made outside a database transaction.
 */
public interface PaymentGateway {

  PaymentMethod method();

  /** False when the current shop has no credentials for this method. */
  boolean available();

  /** True when the order is confirmed first and the money is collected at the door. */
  default boolean payOnDelivery() {
    return false;
  }

  /** Registers the amount with the gateway and returns its reference. */
  String createOrder(Long paymentId, long amountMinor, String currency);

  /** Sent to the browser; null when the method needs none. */
  default String publicKey() {
    return null;
  }

  /** Checks the signature over the raw body. Empty when the event is genuine but of no interest. */
  default Optional<GatewayEvent> verifyWebhook(byte[] rawBody, String signature) {
    throw new UnsupportedOperationException(method() + " has no webhook");
  }

  /** Asks for captured payments, in case a webhook was lost. */
  default List<GatewayEvent> findCaptured(String gatewayRef) {
    return List.of();
  }

  /** Safe to call again after an unclear result. */
  default void refund(String paymentId, long amountMinor) {
    throw new UnsupportedOperationException(method() + " is refunded by hand");
  }
}
