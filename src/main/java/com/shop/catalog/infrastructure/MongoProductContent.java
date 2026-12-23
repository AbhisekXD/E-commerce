package com.shop.catalog.infrastructure;

import com.shop.catalog.application.port.ProductContentPort;
import com.shop.common.tenant.TenantContext;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class MongoProductContent implements ProductContentPort {

  private final MongoTemplate mongo;

  /** Attributes are a list because MongoDB field names cannot hold every name a seller may type ("Size approx."). */
  record Attribute(String name, String value) {}

  /** The id contains the shop, so another shop's document cannot be reached by product id. */
  @Document("product_content")
  record ContentDocument(@Id String id, String tenantId, Long productId, String description, List<Attribute> attributes) {}

  @Override
  public void save(Long productId, String description, Map<String, String> attributes) {
    List<Attribute> list = attributes == null ? List.of()
        : attributes.entrySet().stream().map(e -> new Attribute(e.getKey(), e.getValue())).toList();
    mongo.save(new ContentDocument(id(productId), TenantContext.require().toString(), productId, description, list));
  }

  @Override
  public Optional<Content> find(Long productId) {
    return Optional.ofNullable(mongo.findById(id(productId), ContentDocument.class)).map(d -> {
      Map<String, String> attributes = new LinkedHashMap<>();
      d.attributes().forEach(a -> attributes.put(a.name(), a.value()));
      return new Content(d.description(), attributes);
    });
  }

  private static String id(Long productId) {
    return TenantContext.require() + ":" + productId;
  }
}
