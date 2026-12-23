package com.shop.search.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param alias the name used for reading and writing; the index behind it can be replaced */
@ConfigurationProperties(prefix = "app.search")
record SearchProperties(String alias) {}
