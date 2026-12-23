package com.shop.catalog.application.port;

import java.util.Map;
import java.util.Optional;

/** Free-form product text, whose shape differs per category. Kept outside the relational tables. */
public interface ProductContentPort {

  record Content(String description, Map<String, String> attributes) {}

  void save(Long productId, String description, Map<String, String> attributes);

  Optional<Content> find(Long productId);
}
