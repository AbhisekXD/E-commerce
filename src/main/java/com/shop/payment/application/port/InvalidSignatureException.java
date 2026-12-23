package com.shop.payment.application.port;

import com.shop.common.exception.AppException;
import com.shop.common.exception.ErrorCode;

public class InvalidSignatureException extends AppException {

  public InvalidSignatureException() {
    super(ErrorCode.UNAUTHORIZED, "Invalid webhook signature", null);
  }
}
