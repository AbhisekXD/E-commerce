package com.shop.order.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record ShippingAddress(
    @Column(name = "ship_full_name", nullable = false, updatable = false) String fullName,
    @Column(name = "ship_phone", nullable = false, updatable = false) String phone,
    @Column(name = "ship_line1", nullable = false, updatable = false) String line1,
    @Column(name = "ship_line2", updatable = false) String line2,
    @Column(name = "ship_city", nullable = false, updatable = false) String city,
    @Column(name = "ship_state", nullable = false, updatable = false) String state,
    @Column(name = "ship_pincode", nullable = false, updatable = false) String pincode) {}
