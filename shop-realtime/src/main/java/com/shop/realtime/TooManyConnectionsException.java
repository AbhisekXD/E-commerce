package com.shop.realtime;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
class TooManyConnectionsException extends RuntimeException {

  private final HttpStatus status;

  TooManyConnectionsException(HttpStatus status) {
    super("Too many live connections", null, false, false);
    this.status = status;
  }
}
