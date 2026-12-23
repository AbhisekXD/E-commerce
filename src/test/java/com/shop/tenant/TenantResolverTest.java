package com.shop.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shop.common.tenant.TenantId;
import com.shop.tenant.application.TenantDirectory;
import com.shop.tenant.application.TenantProperties;
import com.shop.tenant.application.TenantResolver;
import com.shop.tenant.domain.Tenant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TenantResolverTest {

  private final TenantDirectory directory = mock(TenantDirectory.class);
  private final TenantResolver resolver = new TenantResolver(directory, new TenantProperties("shops.test", "s3cret"));
  private final Tenant shop = new Tenant(new TenantId(UUID.randomUUID()), "a", "A", true, Map.of());

  @ParameterizedTest
  @ValueSource(strings = {"a.shops.test", "A.Shops.Test", "a.shops.test:8080"})
  void findsShopBySubdomain(String host) {
    when(directory.findBySlug("a")).thenReturn(Optional.of(shop));
    assertThat(resolver.resolve(host, null, null)).contains(shop);
  }

  @Test
  void findsShopByItsOwnDomain() {
    when(directory.findByHost("shop-a.com")).thenReturn(Optional.of(shop));
    assertThat(resolver.resolve("shop-a.com", null, null)).contains(shop);
  }

  @Test
  void nestedSubdomainIsNotAShop() {
    assertThat(resolver.resolve("x.a.shops.test", null, null)).isEmpty();
    verifyNoInteractions(directory);
  }

  @Test
  void trustedHeaderWinsOverHost() {
    when(directory.findById(shop.id())).thenReturn(Optional.of(shop));
    assertThat(resolver.resolve("other.com", shop.id().toString(), "s3cret")).contains(shop);
  }

  @ParameterizedTest
  @ValueSource(strings = {"wrong", ""})
  void headerFromABrowserIsIgnored(String token) {
    when(directory.findByHost("other.com")).thenReturn(Optional.empty());
    assertThat(resolver.resolve("other.com", shop.id().toString(), token)).isEmpty();
    verify(directory).findByHost("other.com");
  }

  @Test
  void malformedHeaderAndMissingHostResolveNothing() {
    when(directory.findById(any())).thenReturn(Optional.of(shop));
    assertThat(resolver.resolve("other.com", "not-a-uuid", "s3cret")).isEmpty();
    assertThat(resolver.resolve(null, null, null)).isEmpty();
  }

  @Test
  void nothingIsTrustedWhenNoTokenIsConfigured() {
    var open = new TenantResolver(directory, new TenantProperties("shops.test", ""));
    assertThat(open.trusted("")).isFalse();
    assertThat(open.trusted(null)).isFalse();
  }
}
