package com.shop.platform;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.shop.support.AbstractIntegrationTest;
import com.shop.support.TestShops;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class PlatformTenantIT extends AbstractIntegrationTest {

  private static final String URL = "/api/platform/tenants";
  @Autowired MockMvc mvc;
  private final RequestPostProcessor admin = TestShops.user(null, UUID.randomUUID(), "PLATFORM_ADMIN");

  private static String body(String slug) {
    return "{\"slug\":\"%s\",\"name\":\"New shop\",\"plan\":\"BASIC\"}".formatted(slug);
  }

  @Test
  void newShopIsServedAndSuspendingItTakesItOffline() throws Exception {
    String slug = "new-" + UUID.randomUUID();
    RequestPostProcessor host = r -> { r.setServerName(slug + ".localhost"); return r; };
    mvc.perform(get("/api/shop").with(host)).andExpect(status().isNotFound()); // cached as unknown

    String created = mvc.perform(post(URL).with(admin).contentType(MediaType.APPLICATION_JSON).content(body(slug)))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    mvc.perform(get("/api/shop").with(host)).andExpect(status().isOk());

    String id = JsonPath.read(created, "$.data.id");
    mvc.perform(patch(URL + "/" + id + "/status").with(admin).contentType(MediaType.APPLICATION_JSON)
        .content("{\"active\":false}")).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("SUSPENDED"));
    mvc.perform(get("/api/shop").with(host)).andExpect(status().isNotFound());
  }

  @Test
  void slugIsUniqueAndValidated() throws Exception {
    String slug = "dup-" + UUID.randomUUID();
    mvc.perform(post(URL).with(admin).contentType(MediaType.APPLICATION_JSON).content(body(slug))).andExpect(status().isCreated());
    mvc.perform(post(URL).with(admin).contentType(MediaType.APPLICATION_JSON).content(body(slug)))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
    mvc.perform(post(URL).with(admin).contentType(MediaType.APPLICATION_JSON).content(body("Bad Slug")))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("slug"));
  }

  @Test
  void hostNamesOfThePlatformAreReserved() throws Exception {
    mvc.perform(post(URL).with(admin).contentType(MediaType.APPLICATION_JSON).content(body("auth")))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].message").value("this name is reserved"));
    mvc.perform(post(URL).with(admin).contentType(MediaType.APPLICATION_JSON).content(body("authentic-" + UUID.randomUUID())))
        .andExpect(status().isCreated());
  }

  @Test
  void onlyPlatformAdminsMayUseIt() throws Exception {
    mvc.perform(get(URL).with(TestShops.user(TestShops.create(), UUID.randomUUID(), "SHOP_ADMIN"))).andExpect(status().isForbidden());
    mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    mvc.perform(get(URL).with(admin)).andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isArray());
  }

  @Test
  void unknownShopIs404() throws Exception {
    mvc.perform(patch(URL + "/" + UUID.randomUUID() + "/status").with(admin).contentType(MediaType.APPLICATION_JSON)
        .content("{\"active\":true}")).andExpect(status().isNotFound());
  }
}
