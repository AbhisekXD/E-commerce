package com.shop.search;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.support.AbstractIntegrationTest;
import com.shop.support.TestShops;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** Elasticsearch does not run in this test base. */
class SearchUnavailableIT extends AbstractIntegrationTest {

  @Autowired MockMvc mvc;

  @Test
  void searchSaysSoAndTheRestOfTheShopWorks() throws Exception {
    var shop = TestShops.create();
    mvc.perform(get("/api/search").param("q", "tee").with(shop.here()))
        .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
    mvc.perform(get("/api/shop").with(shop.here())).andExpect(status().isOk());
  }
}
