package com.shop.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.common.exception.ErrorCode;
import com.shop.common.response.ErrorResponse;
import com.shop.common.util.StringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/** Writes the shared error shape from servlet filters, where the controller advice does not apply. */
@Component
@RequiredArgsConstructor
public class ErrorWriter {

  private final ObjectMapper json;
  private final Clock clock;

  public void write(HttpServletRequest req, HttpServletResponse res, ErrorCode code, String message) throws IOException {
    res.setStatus(code.getStatus().value());
    res.setContentType(MediaType.APPLICATION_JSON_VALUE);
    res.setCharacterEncoding(StandardCharsets.UTF_8.name());
    json.writeValue(res.getOutputStream(), ErrorResponse.builder()
        .timestamp(clock.instant()).status(code.getStatus().value()).code(code.name())
        .message(StringUtils.defaultIfBlank(message, code.getDefaultMessage()))
        .path(req.getRequestURI()).traceId(MDC.get("traceId")).build());
  }
}
