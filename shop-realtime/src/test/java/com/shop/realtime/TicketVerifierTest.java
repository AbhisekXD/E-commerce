package com.shop.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TicketVerifierTest {

  private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
  private TicketVerifier verifier;

  @BeforeEach
  void setUp() throws Exception {
    verifier = new TicketVerifier(Fixtures.properties(8, 10), Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void acceptsAValidTicket() {
    assertThat(verifier.verify(Fixtures.sign(Fixtures.claims(NOW).build())))
        .isEqualTo(new TicketVerifier.Ticket(Fixtures.TENANT, "user-1"));
  }

  @Test
  void refusesAnotherKeyAnotherAlgorithmAndNoSignature() {
    JWTClaimsSet claims = Fixtures.claims(NOW).build();
    refused(Fixtures.sign(claims, UUID.randomUUID().toString(), JWSAlgorithm.HS256), "bad signature");
    refused(Fixtures.sign(claims, Fixtures.SECRET, JWSAlgorithm.HS512), "bad signature");
    refused(new PlainJWT(claims).serialize(), "unreadable ticket");
    refused("not-a-token", "unreadable ticket");
  }

  @Test
  void refusesWrongAudience() {
    refused(Fixtures.sign(Fixtures.claims(NOW).audience("shop-api").build()), "wrong audience");
    refused(Fixtures.sign(Fixtures.claims(NOW).audience((String) null).build()), "wrong audience");
  }

  @Test
  void refusesExpiredEndlessAndTooLongTickets() {
    refused(expiring(NOW.minusSeconds(31)), "expired");
    refused(Fixtures.sign(Fixtures.claims(NOW).expirationTime(null).build()), "expired");
    refused(expiring(NOW.plus(Duration.ofHours(1))), "lifetime too long");
    assertThat(verifier.verify(expiring(NOW.minusSeconds(10)))).isNotNull();
  }

  @Test
  void refusesMissingSubjectOrTenant() {
    refused(Fixtures.sign(Fixtures.claims(NOW).subject(null).build()), "no subject");
    refused(Fixtures.sign(Fixtures.claims(NOW).subject(" ").build()), "no subject");
    refused(Fixtures.sign(Fixtures.claims(NOW).claim("tenant", null).build()), "no tenant");
    refused(Fixtures.sign(Fixtures.claims(NOW).claim("tenant", "shop-a").build()), "no tenant");
  }

  @Test
  void doesNotStartWithAShortSecret() {
    LiveProperties weak = new LiveProperties("short", Duration.ofMinutes(2), List.of("*"), Duration.ofSeconds(1),
        Duration.ofMinutes(1), 1, 1, 1, 1);
    assertThatIllegalStateException().isThrownBy(() -> new TicketVerifier(weak, Clock.systemUTC()));
    assertThat(weak.toString()).doesNotContain("short");
  }

  private static String expiring(Instant when) {
    return Fixtures.sign(Fixtures.claims(NOW).expirationTime(Date.from(when)).build());
  }

  private void refused(String token, String reason) {
    assertThatThrownBy(() -> verifier.verify(token)).isInstanceOf(InvalidTicketException.class).hasMessage(reason);
  }
}
