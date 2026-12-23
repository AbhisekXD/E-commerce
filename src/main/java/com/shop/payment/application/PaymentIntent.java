package com.shop.payment.application;

import com.shop.payment.domain.PaymentMethod;

/** What the browser needs to let the buyer pay. {@code publicKey} is null for cash on delivery. */
public record PaymentIntent(Long paymentId, PaymentMethod method, String gatewayRef, String clientSecret,
    String publicKey, long amountMinor, String currency) {}
