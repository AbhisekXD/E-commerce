package com.shop.support;

import com.shop.common.security.AuthPrincipal;
import com.shop.common.security.PrincipalJwtAuthentication;
import com.shop.common.tenant.TenantId;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Creates shops in the test database and requests that act inside them. */
public final class TestShops {

  public record TestShop(TenantId id, String slug) {
    public String host() {
      return slug + ".localhost";
    }

    /** Sends the request to this shop's host. */
    public RequestPostProcessor here() {
      return request -> {
        request.setServerName(host());
        return request;
      };
    }
  }

  private TestShops() {}

  public static TestShop create() {
    String slug = "shop-" + UUID.randomUUID();
    try (var connection = TestDatabase.asPlatform();
        var ps = connection.prepareStatement(
            "INSERT INTO tenants (slug, name, status) VALUES (?, ?, 'ACTIVE') RETURNING id")) {
      ps.setString(1, slug);
      ps.setString(2, "Test " + slug);
      try (var rs = ps.executeQuery()) {
        rs.next();
        return new TestShop(new TenantId(rs.getObject(1, UUID.class)), slug);
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  /** A logged-in user. {@code shop} is the shop in the token's tenant claim, or null for none. */
  public static RequestPostProcessor user(TestShop shop, UUID subject, String... roles) {
    var jwt = Jwt.withTokenValue("test").header("alg", "none").subject(subject.toString())
        .claim("email", subject + "@shop.test").claim("roles", List.of(roles));
    if (shop != null) {
      jwt.claim("tenant", shop.id().toString());
    }
    var principal = new AuthPrincipal(subject.toString(), subject + "@shop.test", Set.of(roles));
    var authorities = List.of(roles).stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
    return SecurityMockMvcRequestPostProcessors.authentication(
        new PrincipalJwtAuthentication(jwt.build(), principal, authorities));
  }
}
