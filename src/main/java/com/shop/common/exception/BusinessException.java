package com.shop.common.exception;

import java.util.Map;

public class BusinessException extends AppException {

  public BusinessException(String message) {
    super(ErrorCode.BUSINESS_RULE_VIOLATION, message, null);
  }

  protected BusinessException(ErrorCode code, String message, Map<String, Object> details) {
    super(code, message, details);
  }
}
