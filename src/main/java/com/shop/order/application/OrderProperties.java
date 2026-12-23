package com.shop.order.application;

import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param paymentWindow an order not paid within this time expires and its stock is sold to others
 * @param reportingZone decides where a day starts in sales figures
 */
@ConfigurationProperties(prefix = "app.orders")
public record OrderProperties(
    @DefaultValue("PT15M") Duration paymentWindow, @DefaultValue("Asia/Kolkata") ZoneId reportingZone) {}
