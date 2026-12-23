package com.shop.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.common.tenant.TenantContext;
import com.shop.customer.infrastructure.CustomerRepository;
import com.shop.support.AbstractIntegrationTest;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import com.zaxxer.hikari.HikariDataSource;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

class TenancyIT extends AbstractIntegrationTest {

  @Autowired MockMvc mvc;
  @Autowired CustomerRepository customers;
  @Autowired HikariDataSource dataSource;

  private final TestShop a = TestShops.create();
  private final TestShop b = TestShops.create();

  @Test
  void hostSelectsTheShop() throws Exception {
    mvc.perform(get("/api/shop").with(a.here())).andExpect(status().isOk()).andExpect(jsonPath("$.data.slug").value(a.slug()));
    mvc.perform(get("/api/shop").with(b.here())).andExpect(status().isOk()).andExpect(jsonPath("$.data.slug").value(b.slug()));
  }

  @Test
  void unknownHostIs404InTheSharedErrorShape() throws Exception {
    mvc.perform(get("/api/shop").with(r -> { r.setServerName("nobody.example"); return r; }))
        .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
  }

  @Test
  void tokenOfAnotherShopIsForbiddenEvenOnPublicPages() throws Exception {
    var customerOfA = TestShops.user(a, UUID.randomUUID(), "CUSTOMER");
    mvc.perform(get("/api/me").with(b.here()).with(customerOfA)).andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    mvc.perform(get("/api/shop").with(b.here()).with(customerOfA)).andExpect(status().isForbidden());
  }

  @Test
  void tokenWithoutShopCannotUseTheShop() throws Exception {
    mvc.perform(get("/api/me").with(a.here()).with(TestShops.user(null, UUID.randomUUID(), "CUSTOMER")))
        .andExpect(status().isForbidden());
  }

  @Test
  void internalLookupNeedsTheToken() throws Exception {
    mvc.perform(get("/api/internal/shops").param("host", a.host())).andExpect(status().isForbidden());
    mvc.perform(get("/api/internal/shops").param("host", a.host()).header("X-Internal-Token", INTERNAL_TOKEN))
        .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(a.id().toString()));
  }

  @Test
  void repositoriesSeeOnlyTheBoundShop() {
    UUID user = UUID.randomUUID();
    Long id = TenantContext.callAs(a.id(), () -> customers.upsertAndGetId(a.id().value(), user, "x@shop.test"));
    assertThat(TenantContext.<Boolean, RuntimeException>callAs(a.id(), () -> customers.existsById(id))).isTrue();
    assertThat(TenantContext.<Boolean, RuntimeException>callAs(b.id(), () -> customers.existsById(id))).isFalse();
    assertThat(TenantContext.<Long, RuntimeException>callAs(b.id(), () -> customers.count())).isZero();
  }

  @Test
  void databaseRejectsWritingForAnotherShop() {
    assertThatThrownBy(() -> TenantContext.callAs(a.id(),
        () -> customers.upsertAndGetId(b.id().value(), UUID.randomUUID(), "x@shop.test")))
        .hasStackTraceContaining("row-level security");
  }

  @Test
  void noTenantFailsLoudlyAndLeaksNoConnection() {
    for (int i = 0; i < 50; i++) { // more than the pool holds
      assertThatThrownBy(customers::count).hasRootCauseInstanceOf(IllegalStateException.class)
          .hasRootCauseMessage("No tenant in context");
    }
    assertThat(dataSource.getHikariPoolMXBean().getActiveConnections()).isZero();
  }
}
