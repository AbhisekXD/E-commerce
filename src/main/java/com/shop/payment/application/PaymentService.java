package com.shop.payment.application;

import com.shop.common.exception.NotFoundException;
import com.shop.common.tenant.TenantContext;
import com.shop.payment.application.port.PaymentGateway;
import com.shop.payment.domain.Payment;
import com.shop.payment.domain.PaymentMethod;
import com.shop.tenant.application.TenantDirectory;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Not transactional: the gateway is called between two short transactions, never inside one. */
@Service
@RequiredArgsConstructor
public class PaymentService {

  private final PaymentGateways gateways;
  private final PaymentLedger ledger;
  private final TenantDirectory shops;

  public List<PaymentMethod> methods() {
    return gateways.available();
  }

  public PaymentIntent start(Long customerId, Long orderId, PaymentMethod method) {
    PaymentGateway gateway = gateways.of(method);
    Payment payment = ledger.open(customerId, orderId, method, gateway.payOnDelivery());
    if (payment.getGatewayRef() == null) {
      String ref = gateway.createOrder(payment.getId(), payment.getExpectedMinor(), payment.getCurrency());
      payment = ledger.attach(payment.getId(), ref);
    }
    return new PaymentIntent(payment.getId(), method, payment.getGatewayRef(), null, gateway.publicKey(),
        payment.getExpectedMinor(), payment.getCurrency());
  }

  /**
   * The shop comes from the URL, and only that shop's secret can produce a valid signature. A
   * suspended shop is still accepted, because money that was paid has to be recorded.
   */
  public void webhook(String shopSlug, PaymentMethod method, byte[] rawBody, String signature) {
    var shop = shops.findBySlug(shopSlug).orElseThrow(() -> new NotFoundException("Shop", shopSlug));
    TenantContext.runAs(shop.id(), () -> {
      PaymentGateway gateway = gateways.of(method);
      if (gateway.payOnDelivery()) {
        throw new NotFoundException("Webhook", method);
      }
      gateway.verifyWebhook(rawBody, signature).ifPresent(event -> ledger.apply(method, event));
    });
  }
}
