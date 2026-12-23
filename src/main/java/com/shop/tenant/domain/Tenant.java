package com.shop.tenant.domain;

import com.shop.common.tenant.TenantId;
import java.util.Map;

/** A shop on the platform, as request code sees it. */
public record Tenant(TenantId id, String slug, String name, boolean active, Map<String, Object> settings) {}
