package com.shop.common.exception;

/** The caller acted on an outdated copy and should reload before trying again. */
public class ConflictException extends AppException {

  public ConflictException(String message) {
    super(ErrorCode.CONCURRENT_MODIFICATION, message, null);
  }
}
