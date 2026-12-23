package com.shop.tenant.application;

import com.shop.common.tenant.TenantId;
import com.shop.common.util.StringUtils;
import com.shop.tenant.domain.Tenant;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Decides which shop a request is for: a trusted internal header first, then the host name. */
@Component
@RequiredArgsConstructor
public class TenantResolver {

  private final TenantDirectory directory;
  private final TenantProperties properties;

  public Optional<Tenant> resolve(String host, String tenantHeader, String internalToken) {
    if (!StringUtils.isBlank(tenantHeader) && trusted(internalToken)) {
      return parse(tenantHeader).flatMap(directory::findById);
    }
    return StringUtils.isBlank(host) ? Optional.empty() : resolveHost(host);
  }

  public Optional<Tenant> resolveHost(String rawHost) {
    String host = rawHost.toLowerCase(Locale.ROOT).replaceFirst(":\\d+$", "");
    String suffix = "." + properties.platformDomain();
    if (host.endsWith(suffix)) {
      String slug = host.substring(0, host.length() - suffix.length());
      return slug.isEmpty() || slug.contains(".") ? Optional.empty() : directory.findBySlug(slug);
    }
    return directory.findByHost(host);
  }

  public boolean trusted(String token) {
    String expected = properties.internalToken();
    return !StringUtils.isBlank(expected) && token != null && MessageDigest.isEqual(
        expected.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
  }

  private static Optional<TenantId> parse(String raw) {
    try {
      return Optional.of(new TenantId(UUID.fromString(raw)));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }
}
