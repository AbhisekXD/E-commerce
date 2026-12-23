package com.shop.catalog.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.catalog.application.port.ProductContentPort;
import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import com.shop.support.AbstractIntegrationTest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class MongoProductContentIT extends AbstractIntegrationTest {

  @Autowired ProductContentPort content;
  private final TenantId shop = new TenantId(UUID.randomUUID());

  @Test
  void keepsAttributesInOrderAndReplacesThem() {
    Map<String, String> attributes = new LinkedHashMap<>();
    attributes.put("Weight approx.", "180 g");
    attributes.put("$Fabric", "Cotton");
    TenantContext.runAs(shop, () -> {
      content.save(1L, "Soft tee", attributes);
      var stored = content.find(1L).orElseThrow();
      assertThat(stored.description()).isEqualTo("Soft tee");
      assertThat(stored.attributes()).containsExactlyEntriesOf(attributes);

      content.save(1L, "Softer tee", null);
      assertThat(content.find(1L)).contains(new ProductContentPort.Content("Softer tee", Map.of()));
    });
  }

  @Test
  void anotherShopCannotReadIt() {
    TenantContext.runAs(shop, () -> content.save(1L, "Soft tee", Map.of()));
    TenantContext.runAs(new TenantId(UUID.randomUUID()), () -> assertThat(content.find(1L)).isEmpty());
  }
}
