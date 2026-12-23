package com.shop.common.exception;

import java.util.Map;
import lombok.Getter;

/** Root of every exception a service may throw on purpose. */
@Getter
public abstract class AppException extends RuntimeException {

  private final ErrorCode code;
  private final transient Map<String, Object> details;

  protected AppException(ErrorCode code, String message, Map<String, Object> details) {
    super(message != null ? message : code.getDefaultMessage());
    this.code = code;
    this.details = details == null ? Map.of() : Map.copyOf(details);
  }
}
