package com.shop.payment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

class PaymentTest {

  private final Payment payment = Payment.open(1L, PaymentMethod.RAZORPAY, 49_950, "INR");

  @Test
  void theFirstGatewayReferenceStays() {
    payment.attachGatewayRef("order_1");
    payment.attachGatewayRef("order_2");
    assertThat(payment.getGatewayRef()).isEqualTo("order_1");
  }

  @Test
  void amountAndCurrencyMustBothMatch() {
    assertThat(payment.matches(49_950, "INR")).isTrue();
    assertThat(payment.matches(49_949, "INR")).isFalse();
    assertThat(payment.matches(49_950, "USD")).isFalse();
  }

  @Test
  void aRetryAfterAFailureCanStillSucceedButMoneyIsCountedOnce() {
    payment.fail();
    assertThat(payment.settled()).isFalse();
    payment.capture("pay_1", 49_950, "INR");
    assertThat(payment.settled()).isTrue();
    assertThatThrownBy(() -> payment.capture("pay_2", 49_950, "INR")).isInstanceOf(BusinessException.class);
    assertThat(payment.getGatewayPaymentId()).isEqualTo("pay_1");
  }

  @Test
  void onlyReceivedMoneyCanBeReturned() {
    assertThatThrownBy(payment::requestRefund).isInstanceOf(BusinessException.class);
    payment.capture("pay_1", 49_950, "INR");
    payment.requestRefund();
    payment.refunded();
    assertThatThrownBy(payment::refunded).isInstanceOf(BusinessException.class);
  }
}
