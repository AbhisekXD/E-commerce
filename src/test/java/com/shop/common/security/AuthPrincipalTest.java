package com.shop.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AuthPrincipalTest {

  @Test
  void rolesAreAnImmutableCopy() {
    var roles = new HashSet<>(Set.of("CUSTOMER"));
    var principal = new AuthPrincipal("sub", "a@b.c", roles);
    roles.add("SHOP_ADMIN");
    assertThat(principal.roles()).containsExactly("CUSTOMER");
  }

  @Test
  void missingRolesMeanNoRoles() {
    assertThat(new AuthPrincipal("sub", null, null).roles()).isEmpty();
  }
}
