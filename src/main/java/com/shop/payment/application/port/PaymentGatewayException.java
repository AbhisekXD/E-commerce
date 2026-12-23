package com.shop.payment.application.port;

import com.shop.common.exception.AppException;
import com.shop.common.exception.ErrorCode;

public class PaymentGatewayException extends AppException {

  public PaymentGatewayException(String message, Throwable cause) {
    super(ErrorCode.PAYMENT_FAILED, message, null);
    initCause(cause);
  }
}
