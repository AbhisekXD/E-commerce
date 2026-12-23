package com.shop.catalog;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.catalog.application.port.CatalogQueryPort;
import com.shop.common.tenant.TenantContext;
import com.shop.support.AbstractIntegrationTest;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class CatalogIT extends AbstractIntegrationTest {

  private static final String SHIRT = """
      {"slug": "classic-t-shirt", "name": "Classic T-shirt", "categoryId": %s,
       "description": "Soft cotton", "attributes": {"Fabric": "Cotton"},
       "options": [{"name": "Size", "values": ["M", "L"]},
                   {"name": "Color", "values": [{"value": "Red", "swatch": "#d32f2f"}, {"value": "Blue", "swatch": "#1976d2"}]}],
       "variants": [
         {"sku": "TS-L-RED",  "price": 499, "mrp": 699, "values": {"Size": "L", "Color": "Red"},  "initialStock": 0},
         {"sku": "TS-M-RED",  "price": 499, "mrp": 699, "values": {"Size": "M", "Color": "Red"},  "initialStock": 3},
         {"sku": "TS-L-BLUE", "price": 549, "mrp": 799, "values": {"Size": "L", "Color": "Blue"}, "initialStock": 30}]}""";

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired CatalogQueryPort catalog;

  private TestShop shop;
  private RequestPostProcessor seller;

  @BeforeEach
  void newShop() {
    shop = TestShops.create();
    seller = TestShops.user(shop, UUID.randomUUID(), "SHOP_ADMIN");
  }

  private ResultActions guest(String url) throws Exception {
    return mvc.perform(get(url).with(shop.here()));
  }

  private ResultActions seller(MockHttpServletRequestBuilder request, String body) throws Exception {
    return mvc.perform(request.with(shop.here()).with(seller).contentType("application/json").content(body));
  }

  private JsonNode data(ResultActions result) throws Exception {
    return json.readTree(result.andReturn().getResponse().getContentAsString()).get("data");
  }

  private long category(String name) throws Exception {
    return data(seller(post("/api/admin/categories"), "{\"name\": \"%s\"}".formatted(name))
        .andExpect(status().isCreated())).get("id").asLong();
  }

  private JsonNode shirt(Object category) throws Exception {
    return data(seller(post("/api/admin/products"), SHIRT.formatted(category)).andExpect(status().isCreated()));
  }

  private void mug(String slug, int price) throws Exception {
    seller(post("/api/admin/products"), """
        {"slug": "%s", "name": "Mug %s", "variants": [{"sku": "%s", "price": %d, "initialStock": 10}]}"""
        .formatted(slug, slug, slug, price)).andExpect(status().isCreated());
  }

  @Test
  void shopperSeesTheWholeProductPage() throws Exception {
    var created = shirt(null);
    long lowStock = created.at("/variants/1/id").asLong();

    guest("/api/products/classic-t-shirt").andExpect(status().isOk())
        .andExpect(jsonPath("$.data.options[*].name").value(contains("Size", "Color")))
        .andExpect(jsonPath("$.data.options[1].values[0].swatch").value("#d32f2f"))
        .andExpect(jsonPath("$.data.variants[*].stock").value(contains("OUT_OF_STOCK", "LOW_STOCK", "IN_STOCK")))
        .andExpect(jsonPath("$.data.variants[0].optionValueIds").value(hasSize(2)))
        .andExpect(jsonPath("$.data.variants[2].price").value(549.0))
        .andExpect(jsonPath("$.data.defaultVariantId").value(lowStock))
        .andExpect(jsonPath("$.data.content.images").isArray());
    guest("/api/products/" + created.get("id") + "/stock").andExpect(status().isOk())
        .andExpect(jsonPath("$.data['" + lowStock + "']").value("LOW_STOCK"));
  }

  @Test
  void listIsFilteredSortedAndPaged() throws Exception {
    long shirts = category("Shirts");
    shirt(shirts);
    mug("cheap", 99);
    mug("dear", 999);

    guest("/api/products").andExpect(jsonPath("$.data.items[*].slug").value(contains("dear", "cheap", "classic-t-shirt")));
    guest("/api/products?sort=price_asc")
        .andExpect(jsonPath("$.data.items[*].slug").value(contains("cheap", "classic-t-shirt", "dear")));
    guest("/api/products?sort=price_desc&size=2&page=1").andExpect(jsonPath("$.data.totalItems").value(3))
        .andExpect(jsonPath("$.data.items[*].slug").value(contains("cheap")));
    guest("/api/products?category=" + shirts).andExpect(jsonPath("$.data.items", hasSize(1)))
        .andExpect(jsonPath("$.data.items[0].minPrice").value(499.0))
        .andExpect(jsonPath("$.data.items[0].maxPrice").value(549.0))
        .andExpect(jsonPath("$.data.items[0].mrp").value(699.0))
        .andExpect(jsonPath("$.data.items[0].stock").value("IN_STOCK"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"sort=random", "size=0", "size=1000", "page=-1", "category=x"})
  void badListParametersAreRejected(String query) throws Exception {
    guest("/api/products?" + query).andExpect(status().isBadRequest());
  }

  @Test
  void switchedOffProductsAndVariantsDisappear() throws Exception {
    var created = shirt(null);
    long id = created.get("id").asLong();
    long blue = created.at("/variants/2/id").asLong();
    seller(patch("/api/admin/variants/" + blue), "{\"active\": false, \"price\": 450, \"version\": 0}")
        .andExpect(status().isOk()).andExpect(jsonPath("$.data.price").value(450.0)).andExpect(jsonPath("$.data.version").value(1));
    guest("/api/products/classic-t-shirt").andExpect(jsonPath("$.data.variants", hasSize(2)));

    var current = data(mvc.perform(get("/api/admin/products/" + id).with(shop.here()).with(seller)));
    Assertions.assertThat(current.get("version").asLong()).isGreaterThan(created.get("version").asLong());
    Assertions.assertThat(current.at("/variants/1/stock").asInt()).isEqualTo(3);
    seller(patch("/api/admin/products/" + id), "{\"active\": false, \"name\": \"Old shirt\", \"version\": %s}"
        .formatted(current.get("version"))).andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("Old shirt"));

    guest("/api/products/classic-t-shirt").andExpect(status().isNotFound());
    guest("/api/products/" + id + "/stock").andExpect(status().isNotFound());
    guest("/api/products").andExpect(jsonPath("$.data.totalItems").value(0));
    mvc.perform(get("/api/admin/products?q=ts-l").with(shop.here()).with(seller))
        .andExpect(jsonPath("$.data.items[0].active").value(false))
        .andExpect(jsonPath("$.data.items[0].totalStock").value(33))
        .andExpect(jsonPath("$.data.items[0].variantCount").value(3));
    mvc.perform(get("/api/admin/products?q=%25").with(shop.here()).with(seller))
        .andExpect(jsonPath("$.data.totalItems").value(0));
  }

  @Test
  void editingAnOldCopyIsRefused() throws Exception {
    var created = shirt(null);
    String url = "/api/admin/products/" + created.get("id");
    String body = "{\"name\": \"New name\", \"version\": %s}".formatted(created.get("version"));
    seller(patch(url), body).andExpect(status().isOk());
    seller(patch(url), body).andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"));
  }

  @Test
  void invalidProductsLeaveNothingBehind() throws Exception {
    shirt(null);
    seller(post("/api/admin/products"), SHIRT.formatted("null")).andExpect(status().isConflict())
        .andExpect(jsonPath("$.details.slug").value("classic-t-shirt"));
    seller(post("/api/admin/products"), SHIRT.formatted("null").replace("classic-t-shirt", "other"))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.details.sku").value("TS-L-BLUE"));
    seller(post("/api/admin/products"), """
        {"slug": "new", "name": "New", "options": [{"name": "Size", "values": ["M"]}],
         "variants": [{"sku": "N-1", "price": 1, "values": {"Size": "XL"}}]}""")
        .andExpect(status().isUnprocessableEntity());
    seller(post("/api/admin/products"), "{\"slug\": \"Bad Slug\", \"name\": \"\", \"variants\": []}")
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors", hasSize(3)));
    seller(post("/api/admin/products"), SHIRT.formatted(999_999).replace("classic-t-shirt", "x").replace("TS-", "X-"))
        .andExpect(status().isNotFound());
    guest("/api/products").andExpect(jsonPath("$.data.totalItems").value(1));
  }

  @Test
  void categoriesAreManagedBySellers() throws Exception {
    long shirts = category("Shirts");
    long empty = category("Empty");
    shirt(shirts);
    seller(post("/api/admin/categories"), "{\"name\": \"shirts\"}").andExpect(status().isConflict());
    seller(patch("/api/admin/categories/" + shirts), "{\"name\": \"Tees\"}").andExpect(status().isOk());
    seller(delete("/api/admin/categories/" + shirts), "").andExpect(status().isUnprocessableEntity());
    seller(delete("/api/admin/categories/" + empty), "").andExpect(status().isNoContent());
    guest("/api/categories").andExpect(jsonPath("$.data[*].name").value(contains("Tees")));
  }

  @Test
  void onlyTheShopsOwnAdminMayChangeProducts() throws Exception {
    var id = shirt(null).get("id");
    var other = TestShops.create();
    mvc.perform(get("/api/products/classic-t-shirt").with(other.here())).andExpect(status().isNotFound());
    mvc.perform(get("/api/admin/products/" + id).with(other.here())
        .with(TestShops.user(other, UUID.randomUUID(), "SHOP_ADMIN"))).andExpect(status().isNotFound());
    for (String role : List.of("CUSTOMER", "SHOP_STAFF")) {
      mvc.perform(get("/api/admin/products").with(shop.here()).with(TestShops.user(shop, UUID.randomUUID(), role)))
          .andExpect(status().isForbidden());
    }
    mvc.perform(get("/api/admin/products").with(shop.here())).andExpect(status().isUnauthorized());
  }

  @Test
  void otherModulesGetVariantSnapshots() throws Exception {
    long variant = shirt(null).at("/variants/0/id").asLong();
    var found = TenantContext.<Map<Long, CatalogQueryPort.VariantSnapshot>, RuntimeException>callAs(shop.id(),
        () -> catalog.variants(List.of(variant, -1L)));
    Assertions.assertThat(found).containsOnlyKeys(variant);
    Assertions.assertThat(found.get(variant).label()).isEqualTo("L / Red");
    Assertions.assertThat(found.get(variant).sellable()).isTrue();
    Assertions.assertThat(found.get(variant).price()).isEqualByComparingTo("499");
  }
}
