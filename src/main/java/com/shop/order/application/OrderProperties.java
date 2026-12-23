package com.shop.order.application;

import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code reportingZone} decides where a day starts in sales figures. */
@ConfigurationProperties(prefix = "app.orders")
public record OrderProperties(@DefaultValue("Asia/Kolkata") ZoneId reportingZone) {}
