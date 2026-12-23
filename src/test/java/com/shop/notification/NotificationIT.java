package com.shop.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.shop.common.event.DomainEvent;
import com.shop.common.event.OrderStatusChangedEvent;
import com.shop.common.event.PaymentCapturedEvent;
import com.shop.common.event.PaymentFailedEvent;
import com.shop.common.tenant.TenantContext;
import com.shop.notification.application.NotificationService;
import com.shop.support.AbstractIntegrationTest;
import com.shop.support.TestCustomers;
import com.shop.support.TestDatabase;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

class NotificationIT extends AbstractIntegrationTest {

  private static final String URL = "/api/notifications";

  @Autowired MockMvc mvc;
  @Autowired NotificationService service;
  @Autowired TransactionTemplate tx;

  private final UUID subject = UUID.randomUUID();
  private long customer;
  private RequestPostProcessor buyer;
  private TestShop shop;

  @BeforeEach
  void createShop() {
    shop = TestShops.create();
    customer = TestCustomers.create(shop, subject);
    buyer = TestShops.user(shop, subject, "CUSTOMER");
  }

  private void handle(DomainEvent event) {
    TenantContext.runAs(shop.id(), () -> tx.executeWithoutResult(s -> service.on(event)));
  }

  private OrderStatusChangedEvent order(long id, String status) {
    return new OrderStatusChangedEvent(id, customer, subject.toString(), status, BigDecimal.TEN, 1);
  }

  @Test
  void tellsTheBuyerOnceAboutEachStepAndRemembersWhatWasRead() throws Exception {
    handle(order(88, "PENDING_PAYMENT"));
    handle(new PaymentFailedEvent(88L, 5L, "declined"));
    handle(order(88, "PAID"));
    handle(order(88, "PAID"));
    handle(new PaymentCapturedEvent(88L, 6L, 1000, "INR"));
    handle(order(88, "SHIPPED"));

    String body = mvc.perform(get(URL).param("size", "2").with(shop.here()).with(buyer)).andExpect(status().isOk())
        .andExpect(jsonPath("$.data.totalItems").value(3))
        .andExpect(jsonPath("$.data.items[0].title").value("Order #88 is on its way"))
        .andExpect(jsonPath("$.data.items[0].link").value("/orders/88"))
        .andExpect(jsonPath("$.data.items[0].read").value(false))
        .andExpect(jsonPath("$.data.items[1].title").value("Order #88 is confirmed"))
        .andReturn().getResponse().getContentAsString();
    mvc.perform(get(URL).param("size", "2").param("page", "1").with(shop.here()).with(buyer))
        .andExpect(jsonPath("$.data.items[0].title").value("A payment attempt for order #88 was declined. You can still try again"));

    int id = JsonPath.read(body, "$.data.items[0].id");
    for (int i = 0; i < 2; i++) {
      mvc.perform(post(URL + "/" + id + "/read").with(shop.here()).with(buyer)).andExpect(status().isNoContent());
    }
    mvc.perform(get(URL).with(shop.here()).with(buyer)).andExpect(jsonPath("$.data.items[0].read").value(true))
        .andExpect(jsonPath("$.data.items[1].read").value(false));

    try (var c = TestDatabase.asPlatform(); var rs = c.createStatement().executeQuery(
        "SELECT count(*) FROM outbox_events WHERE event_type = 'NotificationCreatedEvent' AND tenant_id = '" + shop.id() + "'")) {
      rs.next();
      assertThat(rs.getInt(1)).isEqualTo(3);
    }
  }

  @Test
  void repeatedDeclinesAreToldOnceButAWrongAmountIsToldToo() throws Exception {
    handle(order(90, "PENDING_PAYMENT"));
    handle(new PaymentFailedEvent(90L, 7L, "card declined"));
    handle(new PaymentFailedEvent(90L, 7L, null));
    handle(new PaymentFailedEvent(90L, 7L, "AMOUNT_MISMATCH"));
    mvc.perform(get(URL).with(shop.here()).with(buyer)).andExpect(jsonPath("$.data.totalItems").value(2))
        .andExpect(jsonPath("$.data.items[0].title").value("The amount paid for order #90 does not match its total"));
  }

  @Test
  void aBuyerSeesAndChangesOnlyTheirOwn() throws Exception {
    handle(order(89, "PAID"));
    String body = mvc.perform(get(URL).with(shop.here()).with(buyer)).andReturn().getResponse().getContentAsString();
    int id = JsonPath.read(body, "$.data.items[0].id");

    var stranger = TestShops.user(shop, UUID.randomUUID(), "CUSTOMER");
    mvc.perform(get(URL).with(shop.here()).with(stranger)).andExpect(jsonPath("$.data.items").isEmpty());
    mvc.perform(post(URL + "/" + id + "/read").with(shop.here()).with(stranger)).andExpect(status().isNotFound());
    mvc.perform(get(URL).with(shop.here())).andExpect(status().isUnauthorized());
    mvc.perform(get(URL).with(shop.here()).with(TestShops.user(shop, UUID.randomUUID(), "SHOP_STAFF")))
        .andExpect(status().isForbidden());
  }

  @Test
  void aPaymentForAnOrderNotYetKnownIsRetriedLater() {
    assertThatThrownBy(() -> handle(new PaymentFailedEvent(999L, 1L, "declined"))).hasMessageContaining("not known yet");
  }
}
