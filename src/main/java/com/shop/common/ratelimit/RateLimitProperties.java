package com.shop.common.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Limits inside the app. The edge proxy limits per IP address as well. */
@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("100") int userPerSecond,
    @DefaultValue("2000") int tenantPerSecond,
    @DefaultValue("10") int checkoutPerMinute,
    @DefaultValue("50") int concurrentCheckoutsPerTenant) {}
