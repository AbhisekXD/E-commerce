package com.shop.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.common.tenant.TenantContext;
import com.shop.customer.application.ShopMembership;
import com.shop.customer.infrastructure.CustomerRepository;
import com.shop.support.AbstractIntegrationTest;
import com.shop.support.TestShops;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

class CustomerIT extends AbstractIntegrationTest {

  @Autowired MockMvc mvc;
  @Autowired CustomerRepository customers;
  @MockitoBean ShopMembership membership;

  @Test
  void parallelFirstRequestsCreateOneProfile() throws Exception {
    var shop = TestShops.create();
    var user = TestShops.user(shop, UUID.randomUUID(), "CUSTOMER");
    try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
      var calls = IntStream.range(0, 8)
          .mapToObj(i -> exec.submit(() -> mvc.perform(get("/api/me").with(shop.here()).with(user))
              .andExpect(status().isOk()).andExpect(jsonPath("$.data.roles[0]").value("CUSTOMER")))).toList();
      for (var call : calls) {
        call.get();
      }
    }
    assertThat(TenantContext.<Long, RuntimeException>callAs(shop.id(), () -> customers.count())).isEqualTo(1);
  }

  @Test
  void loginIsRequired() throws Exception {
    mvc.perform(get("/api/me").with(TestShops.create().here())).andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }

  @Test
  void newUserJoinsTheShopTheySignedUpOn() throws Exception {
    var shop = TestShops.create();
    var subject = UUID.randomUUID();
    mvc.perform(post("/api/me/join").with(shop.here()).with(TestShops.user(null, subject, "CUSTOMER")))
        .andExpect(status().isNoContent());
    verify(membership).join(subject.toString(), shop.id());
  }
}
