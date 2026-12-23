package com.shop.payment.application;

import com.shop.common.exception.BusinessException;
import com.shop.payment.application.port.PaymentGateway;
import com.shop.payment.domain.PaymentMethod;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Factory: Spring supplies every strategy, this picks one the current shop may use. */
@Component
class PaymentGateways {

  private final Map<PaymentMethod, PaymentGateway> byMethod;

  PaymentGateways(List<PaymentGateway> gateways) {
    this.byMethod = gateways.stream().collect(Collectors.toUnmodifiableMap(PaymentGateway::method, Function.identity()));
  }

  PaymentGateway of(PaymentMethod method) {
    PaymentGateway gateway = byMethod.get(method);
    if (gateway == null || !gateway.available()) {
      throw new BusinessException("Payment method %s is not available in this shop".formatted(method));
    }
    return gateway;
  }

  List<PaymentMethod> available() {
    return byMethod.values().stream().filter(PaymentGateway::available).map(PaymentGateway::method).sorted().toList();
  }

  /** Methods whose money moves through a gateway, so it can be polled and refunded. */
  List<PaymentGateway> online() {
    return byMethod.values().stream().filter(g -> !g.payOnDelivery() && g.available()).toList();
  }
}
