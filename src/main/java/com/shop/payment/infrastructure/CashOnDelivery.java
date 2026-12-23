package com.shop.payment.infrastructure;

import com.shop.payment.application.port.PaymentGateway;
import com.shop.payment.domain.PaymentMethod;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class CashOnDelivery implements PaymentGateway {

  private final boolean enabled;

  CashOnDelivery(@Value("${app.payments.cash-on-delivery:true}") boolean enabled) {
    this.enabled = enabled;
  }

  @Override
  public PaymentMethod method() {
    return PaymentMethod.COD;
  }

  @Override
  public boolean available() {
    return enabled;
  }

  @Override
  public boolean payOnDelivery() {
    return true;
  }

  @Override
  public String createOrder(Long paymentId, long amountMinor, String currency) {
    throw new UnsupportedOperationException("Cash on delivery involves no gateway");
  }
}
