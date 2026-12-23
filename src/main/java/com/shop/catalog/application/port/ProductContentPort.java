package com.shop.catalog.application.port;

import java.util.Map;
import java.util.Optional;

/** Descriptive content of a product. It never decides a price or stock. */
public interface ProductContentPort {

  record Content(String description, Map<String, String> attributes) {}

  void save(Long productId, String description, Map<String, String> attributes);

  Optional<Content> find(Long productId);
}
