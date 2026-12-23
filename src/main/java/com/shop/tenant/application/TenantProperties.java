package com.shop.tenant.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param platformDomain shops without their own domain are served from {@code {slug}.platformDomain}
 * @param internalToken shared with the Next.js server; without it X-Tenant-Id is ignored
 */
@ConfigurationProperties(prefix = "app.tenancy")
public record TenantProperties(String platformDomain, String internalToken) {}
