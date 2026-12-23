package com.shop.common.util;

import com.shop.common.security.AuthPrincipal;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtils {

  private SecurityUtils() {
    throw new AssertionError("utility class");
  }

  public static AuthPrincipal currentUser() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !(auth.getPrincipal() instanceof AuthPrincipal principal)) {
      throw new AuthenticationCredentialsNotFoundException("Not logged in");
    }
    return principal;
  }
}
