package com.shop.common.security;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** Maps the flat {@code roles} claim to authorities and the token to an {@link AuthPrincipal}. */
final class KeycloakJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

  @Override
  public AbstractAuthenticationToken convert(Jwt jwt) {
    List<String> roles = Optional.ofNullable(jwt.getClaimAsStringList("roles")).orElse(List.of());
    var authorities = roles.stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
    var principal = new AuthPrincipal(jwt.getSubject(), jwt.getClaimAsString("email"), Set.copyOf(roles));
    return new PrincipalJwtAuthentication(jwt, principal, authorities);
  }
}
