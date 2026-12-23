package com.shop.live.application;

import java.util.Map;

/** What a browser receives. Lower versions than the last one seen can be ignored. */
public record LiveMessage(String type, String id, Map<String, Object> data, long version) {}
