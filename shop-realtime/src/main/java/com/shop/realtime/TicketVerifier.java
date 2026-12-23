package com.shop.realtime;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Checks the short-lived {@code live_ticket} cookie that the Next.js server signs. */
@Component
class TicketVerifier {

  static final String AUDIENCE = "shop-live";
  private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);
  private static final int MIN_SECRET_BYTES = 32;

  /** Who may listen: a Keycloak user in one shop. */
  record Ticket(UUID tenantId, String subject) {}

  private final JWSVerifier signature;
  private final Duration maxLifetime;
  private final Clock clock;

  TicketVerifier(LiveProperties properties, Clock clock) throws JOSEException {
    byte[] secret = properties.ticketSecret().getBytes(StandardCharsets.UTF_8);
    if (secret.length < MIN_SECRET_BYTES) {
      throw new IllegalStateException("LIVE_TICKET_SECRET needs at least " + MIN_SECRET_BYTES + " bytes");
    }
    this.signature = new MACVerifier(secret);
    this.maxLifetime = properties.maxTicketLifetime();
    this.clock = clock;
  }

  Ticket verify(String token) {
    try {
      SignedJWT jwt = SignedJWT.parse(token);
      if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm()) || !jwt.verify(signature)) {
        throw new InvalidTicketException("bad signature");
      }
      JWTClaimsSet claims = jwt.getJWTClaimsSet();
      if (!claims.getAudience().contains(AUDIENCE)) {
        throw new InvalidTicketException("wrong audience");
      }
      checkExpiry(claims.getExpirationTime());
      String subject = claims.getSubject();
      if (subject == null || subject.isBlank()) {
        throw new InvalidTicketException("no subject");
      }
      return new Ticket(tenant(claims.getStringClaim("tenant")), subject);
    } catch (ParseException | JOSEException e) {
      throw new InvalidTicketException("unreadable ticket");
    }
  }

  private void checkExpiry(Date expiry) {
    Instant now = clock.instant();
    if (expiry == null || expiry.toInstant().isBefore(now.minus(CLOCK_SKEW))) {
      throw new InvalidTicketException("expired");
    }
    if (expiry.toInstant().isAfter(now.plus(maxLifetime).plus(CLOCK_SKEW))) {
      throw new InvalidTicketException("lifetime too long");
    }
  }

  private static UUID tenant(String value) {
    try {
      return UUID.fromString(value == null ? "" : value);
    } catch (IllegalArgumentException e) {
      throw new InvalidTicketException("no tenant");
    }
  }
}
