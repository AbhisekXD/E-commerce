package com.shop.common.response;

import java.time.Instant;
import lombok.Builder;

@Builder
public record ApiResponse<T>(boolean success, String message, T data, Instant timestamp) {

  public static <T> ApiResponse<T> ok(T data) {
    return ApiResponse.<T>builder().success(true).message("OK").data(data).timestamp(Instant.now()).build();
  }
}
