package com.shop.common.security;

import java.util.Collection;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.AbstractOAuth2TokenAuthenticationToken;

/** A verified token whose principal is our own {@link AuthPrincipal}. */
public final class PrincipalJwtAuthentication extends AbstractOAuth2TokenAuthenticationToken<Jwt> {

  private static final long serialVersionUID = 1L;

  public PrincipalJwtAuthentication(Jwt jwt, AuthPrincipal principal, Collection<? extends GrantedAuthority> authorities) {
    super(jwt, principal, jwt, authorities);
    setAuthenticated(true);
  }

  @Override
  public java.util.Map<String, Object> getTokenAttributes() {
    return getToken().getClaims();
  }

  @Override
  public String getName() {
    return ((AuthPrincipal) getPrincipal()).subject();
  }

  /** The shop this token was issued for, or null for platform staff and newly registered users. */
  public String tenant() {
    return getToken().getClaimAsString("tenant");
  }
}
