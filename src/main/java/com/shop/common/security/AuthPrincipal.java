package com.shop.common.security;

import java.util.Set;

/** The logged-in user. {@code subject} is the Keycloak user id (a UUID). */
public record AuthPrincipal(String subject, String email, Set<String> roles) {

  public AuthPrincipal {
    roles = roles == null ? Set.of() : Set.copyOf(roles);
  }
}
