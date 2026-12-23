package com.shop.realtime;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param ticketSecret shared with the Next.js server only; its UTF-8 bytes are the HS256 key
 * @param maxTicketLifetime tickets that claim to live longer than this are refused
 * @param allowedOriginPatterns browser origins that may open streams with cookies
 * @param bufferSize messages kept for one slow browser before the oldest are dropped
 * @param maxStreamDuration a stream is closed after about this long; the browser opens a new one
 */
@Validated
@ConfigurationProperties("app.live")
public record LiveProperties(
    @NotNull String ticketSecret,
    @NotNull Duration maxTicketLifetime,
    @NotEmpty List<String> allowedOriginPatterns,
    @NotNull Duration heartbeat,
    @NotNull Duration maxStreamDuration,
    @Min(1) int bufferSize,
    @Min(1) int maxConnections,
    @Min(1) int maxConnectionsPerUser,
    @Min(1) int maxConnectionsPerIp) {

  /** Keeps the secret out of logs. */
  @Override
  public String toString() {
    return "LiveProperties[maxConnections=" + maxConnections + "]";
  }
}
