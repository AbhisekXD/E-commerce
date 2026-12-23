package com.shop.realtime;

/** One relayed message. {@code json} is passed to the browser exactly as it was published. */
record LiveEvent(String type, String json) {}
