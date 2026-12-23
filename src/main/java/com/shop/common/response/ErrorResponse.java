package com.shop.common.response;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.Singular;

@Builder
public record ErrorResponse(
    Instant timestamp,
    int status,
    String code,
    String message,
    String path,
    String traceId,
    @Singular List<FieldError> fieldErrors,
    Map<String, Object> details) {

  public record FieldError(String field, String message, Object rejected) {}
}
