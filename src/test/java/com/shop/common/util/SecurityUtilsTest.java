package com.shop.common.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.shop.common.security.AuthPrincipal;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class SecurityUtilsTest {

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void returnsTheLoggedInPrincipal() {
    var me = new AuthPrincipal("sub", "a@b.c", Set.of("CUSTOMER"));
    login(me);
    assertThat(SecurityUtils.currentUser()).isEqualTo(me);
  }

  @Test
  void failsWhenNotLoggedIn() {
    assertThatExceptionOfType(AuthenticationCredentialsNotFoundException.class)
        .isThrownBy(SecurityUtils::currentUser);
  }

  @Test
  void anonymousPrincipalDoesNotCount() {
    login("anonymousUser");
    assertThatExceptionOfType(AuthenticationCredentialsNotFoundException.class)
        .isThrownBy(SecurityUtils::currentUser);
  }

  private static void login(Object principal) {
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
  }
}
