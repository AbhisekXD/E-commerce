package com.shop.realtime;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

final class Fixtures {

  static final UUID TENANT = UUID.fromString("11111111-1111-4111-8111-111111111111");
  static final UUID OTHER_TENANT = UUID.fromString("22222222-2222-4222-8222-222222222222");
  /** Random per run and 72 bytes long, so it is valid for every HS algorithm. */
  static final String SECRET = UUID.randomUUID() + UUID.randomUUID().toString();

  private Fixtures() {}

  static LiveProperties properties(int buffer, int total) {
    return new LiveProperties(SECRET, Duration.ofMinutes(2), List.of("http://localhost:3000"),
        Duration.ofSeconds(20), Duration.ofMinutes(30), buffer, total, 2, 2);
  }

  static JWTClaimsSet.Builder claims(Instant now) {
    return new JWTClaimsSet.Builder().subject("user-1").audience(TicketVerifier.AUDIENCE)
        .claim("tenant", TENANT.toString()).expirationTime(Date.from(now.plusSeconds(120)));
  }

  static String sign(JWTClaimsSet claims, String secret, JWSAlgorithm algorithm) {
    try {
      SignedJWT jwt = new SignedJWT(new JWSHeader(algorithm), claims);
      jwt.sign(new MACSigner(secret));
      return jwt.serialize();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  static String sign(JWTClaimsSet claims) {
    return sign(claims, SECRET, JWSAlgorithm.HS256);
  }
}
