package com.shop.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.jayway.jsonpath.JsonPath;
import com.shop.common.bloom.MembershipFilter;
import com.shop.common.cache.CacheNames;
import com.shop.common.cache.TenantCache;
import com.shop.common.event.DomainEvent;
import com.shop.common.event.EventPublisher;
import com.shop.common.event.OrderStatusChangedEvent;
import com.shop.common.event.PaymentFailedEvent;
import com.shop.common.event.ProductChangedEvent;
import com.shop.common.event.StockStatusChangedEvent;
import com.shop.common.tenant.TenantContext;
import com.shop.catalog.application.CategoryService;
import com.shop.catalog.application.ProductAdminService;
import com.shop.catalog.application.ProductCommands.CreateProduct;
import com.shop.catalog.application.ProductCommands.UpdateProduct;
import com.shop.catalog.application.ProductCommands.Variant;
import com.shop.catalog.application.SlugFilterWarmUp;
import com.shop.support.AbstractMessagingTest;
import com.shop.support.TestCustomers;
import com.shop.support.TestDatabase;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.awaitility.core.ConditionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

/** From a committed change, through the outbox and Kafka, to everything that reacts to it. */
class EventFlowIT extends AbstractMessagingTest {

  @Autowired MockMvc mvc;
  @Autowired ProductAdminService products;
  @Autowired CategoryService categories;
  @Autowired EventPublisher publisher;
  @Autowired TransactionTemplate tx;
  @Autowired ElasticsearchClient elastic;
  @Autowired TenantCache cache;
  @Autowired MembershipFilter slugs;
  @Autowired SlugFilterWarmUp warmUp;
  @Autowired RedisConnectionFactory redis;
  @Autowired KafkaTemplate<String, String> kafka;

  private TestShop shop;

  @BeforeEach
  void createShop() {
    shop = TestShops.create();
  }

  private static ConditionFactory soon() {
    return await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100));
  }

  private void publish(TestShop where, DomainEvent... events) {
    TenantContext.runAs(where.id(), () -> tx.executeWithoutResult(s -> List.of(events).forEach(publisher::publish)));
  }

  private static ProductChangedEvent product(long id, String name, long version) {
    return new ProductChangedEvent(id, "p-" + id, name, null, null, true, BigDecimal.ONE, BigDecimal.ONE,
        "Soft combed cotton", null, version);
  }

  private long create(TestShop where, String slug, String name, Long category, String price) {
    var variants = List.of(new Variant(slug, new BigDecimal(price), null, null, 50));
    return TenantContext.callAs(where.id(), () ->
        products.create(new CreateProduct(slug, name, category, null, variants, "Soft combed cotton", null))).id();
  }

  private String indexedName(long productId) throws Exception {
    return elastic.get(g -> g.index("products").id(shop.id() + ":" + productId), java.util.Map.class).source()
        .get("name").toString();
  }

  private List<String> search(TestShop where, String query) throws Exception {
    // The first search may come before the first product created the index.
    elastic.indices().refresh(r -> r.index("products").ignoreUnavailable(true));
    String body = mvc.perform(get("/api/search").param("q", query).with(where.here())).andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();
    return JsonPath.read(body, "$.data.items[*].name");
  }

  private int handled(String group) {
    try (var c = TestDatabase.asPlatform(); var ps = c.prepareStatement(
        "SELECT count(*) FROM processed_events WHERE tenant_id = ? AND consumer_group = ?")) {
      ps.setObject(1, shop.id().value());
      ps.setString(2, group);
      try (var rs = ps.executeQuery()) {
        rs.next();
        return rs.getInt(1);
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  @Test
  void productsBecomeSearchableInTheirOwnShopOnly() throws Exception {
    TestShop other = TestShops.create();
    long shirts = TenantContext.callAs(shop.id(), () -> categories.create("T-shirts")).id();
    create(shop, "tee", "Classic round-neck tee", shirts, "499.00");
    create(shop, "jacket", "Denim jacket", null, "2499.00");
    long hidden = create(shop, "hidden", "Classic hidden tee", shirts, "1.00");
    TenantContext.runAs(shop.id(), () -> products.update(hidden,
        new UpdateProduct(null, null, false, null, null, products.get(hidden).version())));
    create(other, "mug", "Classic mug", null, "299.00");

    soon().untilAsserted(() -> assertThat(search(shop, "classic")).containsExactly("Classic round-neck tee"));
    soon().untilAsserted(() -> assertThat(search(shop, "")).containsExactly("Denim jacket", "Classic round-neck tee"));
    assertThat(search(shop, "clasic")).as("typo").containsExactly("Classic round-neck tee");
    assertThat(search(shop, "round ne")).as("still typing").containsExactly("Classic round-neck tee");
    assertThat(search(shop, "mug")).isEmpty();
    mvc.perform(get("/api/search").param("q", "cotton").param("category", String.valueOf(shirts)).with(shop.here()))
        .andExpect(jsonPath("$.data.totalItems").value(1))
        .andExpect(jsonPath("$.data.items[0].slug").value("tee"))
        .andExpect(jsonPath("$.data.items[0].minPrice").value(499.0))
        .andExpect(jsonPath("$.data.items[0].stock").value("IN_STOCK"));
  }

  @Test
  void anOlderVersionNeverReplacesANewerOne() throws Exception {
    publish(shop, product(1, "Newest name", 5));
    soon().until(() -> handled("search-indexer") == 1);
    publish(shop, product(1, "Outdated name", 4));
    soon().until(() -> handled("search-indexer") == 2);
    assertThat(indexedName(1)).isEqualTo("Newest name");
    publish(shop, product(1, "Even newer", 6));
    soon().until(() -> handled("search-indexer") == 3);
    assertThat(indexedName(1)).isEqualTo("Even newer");
  }

  @Test
  void aProductChangeEvictsItsPageAndExtendsTheSlugFilter() {
    TenantContext.runAs(shop.id(), () -> {
      cache.get(CacheNames.PRODUCT_PAGE, "p-9", String.class, Duration.ofMinutes(5), () -> "old page");
      warmUp.fillMissing();
      // A scheduled run may hold the lock at this moment, in which case it does the same work.
    });
    soon().until(() -> TenantContext.callAs(shop.id(), slugs::isReady));
    TenantContext.runAs(shop.id(), () -> assertThat(slugs.mightContain("p-9")).isFalse());

    publish(shop, product(9, "Tee", 1));

    TenantContext.runAs(shop.id(), () -> assertThat(slugs.mightContain("p-9")).as("at once").isTrue());
    soon().until(() -> handled("bloom-updater") == 1 && handled("cache-invalidator") == 1);
    TenantContext.runAs(shop.id(), () -> assertThat(
        cache.get(CacheNames.PRODUCT_PAGE, "p-9", String.class, Duration.ofMinutes(5), () -> "new page"))
        .isEqualTo("new page"));
  }

  @Test
  void stockAndOrderChangesReachTheLiveChannelsAndTheBuyersNotifications() throws Exception {
    UUID subject = UUID.randomUUID();
    long customer = TestCustomers.create(shop, subject);
    List<String> live = new CopyOnWriteArrayList<>();
    var container = new RedisMessageListenerContainer();
    container.setConnectionFactory(redis);
    container.addMessageListener((message, pattern) -> live.add(
        new String(message.getChannel(), StandardCharsets.UTF_8) + " " + new String(message.getBody(), StandardCharsets.UTF_8)),
        new PatternTopic("live:t:" + shop.id() + ":*"));
    container.afterPropertiesSet();
    container.start();
    try {
      publish(shop, new StockStatusChangedEvent(4L, 41L, "OUT_OF_STOCK", 9),
          new OrderStatusChangedEvent(88L, customer, subject.toString(), "PAID", BigDecimal.TEN, 2));

      String user = "live:t:" + shop.id() + ":user:" + subject;
      soon().untilAsserted(() -> {
        assertThat(live).anySatisfy(m -> assertThat(m).startsWith("live:t:" + shop.id() + ":product:4 ")
            .contains("\"type\":\"stock\"", "\"id\":\"41\"", "\"status\":\"OUT_OF_STOCK\"", "\"version\":9"));
        assertThat(live).anySatisfy(m -> assertThat(m).startsWith(user).contains("\"type\":\"order\"", "\"PAID\""));
        assertThat(live).anySatisfy(m -> assertThat(m).startsWith(user)
            .contains("\"type\":\"notification\"", "Order #88 is confirmed", "/orders/88"));
      });
    } finally {
      container.destroy();
    }
    RequestPostProcessor buyer = TestShops.user(shop, subject, "CUSTOMER");
    mvc.perform(get("/api/notifications").with(shop.here()).with(buyer))
        .andExpect(jsonPath("$.data.totalItems").value(1));
  }

  @Test
  void aMessageDeliveredTwiceIsHandledOnce() {
    UUID eventId = UUID.randomUUID();
    kafka.send(message("shop.catalog.v1", eventId, "ProductChangedEvent", PRODUCT_JSON));
    kafka.send(message("shop.catalog.v1", eventId, "ProductChangedEvent", PRODUCT_JSON));
    UUID last = UUID.randomUUID();
    kafka.send(message("shop.catalog.v1", last, "ProductChangedEvent", PRODUCT_JSON));

    // Same key, so the third message is read after both copies.
    soon().until(() -> handled("search-indexer") >= 2);
    assertThat(handled("search-indexer")).isEqualTo(2);
  }

  @Test
  void aFailedMessageIsParkedAndCanBeReplayedOnceTheCauseIsFixed() throws Exception {
    UUID subject = UUID.randomUUID();
    long customer = TestCustomers.create(shop, subject);
    var admin = TestShops.user(null, UUID.randomUUID(), "PLATFORM_ADMIN");
    long order = Math.abs(UUID.randomUUID().getMostSignificantBits() >> 20);

    publish(shop, new PaymentFailedEvent(order, 5L, "declined")); // its order is unknown: retries, then parked
    soon().untilAsserted(() -> assertThat(parked("shop.payments.v1.DLT")).isTrue());
    assertThat(handled("notification-service")).isZero();

    publish(shop, new OrderStatusChangedEvent(order, customer, subject.toString(), "PENDING_PAYMENT", BigDecimal.TEN, 1));
    soon().until(() -> handled("notification-service") == 1);
    mvc.perform(post("/api/platform/dlt/shop.payments.v1/replay").with(admin)).andExpect(status().isOk())
        .andExpect(jsonPath("$.data.messages").value(1));

    soon().untilAsserted(() -> mvc.perform(get("/api/notifications").with(shop.here())
            .with(TestShops.user(shop, subject, "CUSTOMER")))
        .andExpect(jsonPath("$.data.items[0].title").value("A payment attempt for order #" + order + " was declined. You can still try again")));
    mvc.perform(post("/api/platform/dlt/shop.payments.v1/replay").with(admin))
        .andExpect(jsonPath("$.data.messages").value(0));
    mvc.perform(post("/api/platform/dlt/unknown/replay").with(admin)).andExpect(status().isNotFound());
    mvc.perform(post("/api/platform/dlt/shop.payments.v1/replay").with(TestShops.user(shop, subject, "SHOP_ADMIN")))
        .andExpect(status().isForbidden());
  }

  @Test
  void anUnreadableMessageDoesNotStopTheOnesBehindIt() {
    var broken = new ProducerRecord<>("shop.catalog.v1", shop.id() + ":1", "not json");
    kafka.send(broken);
    kafka.send(message("shop.catalog.v1", UUID.randomUUID(), "ProductChangedEvent", PRODUCT_JSON));
    soon().until(() -> handled("search-indexer") == 1);
  }

  private static final String PRODUCT_JSON = """
      {"productId":1,"slug":"p-1","name":"Tee","active":true,"minPrice":1,"maxPrice":1,"version":1}""";

  private ProducerRecord<String, String> message(String topic, UUID eventId, String type, String data) {
    var message = new ProducerRecord<>(topic, shop.id() + ":1", "{\"type\":\"" + type + "\",\"data\":" + data + "}");
    message.headers().add("eventId", eventId.toString().getBytes(StandardCharsets.UTF_8))
        .add("eventType", type.getBytes(StandardCharsets.UTF_8))
        .add("tenantId", shop.id().toString().getBytes(StandardCharsets.UTF_8));
    return message;
  }

  @Autowired org.springframework.kafka.core.KafkaAdmin kafkaAdmin;

  private boolean parked(String topic) throws Exception {
    try (var admin = org.apache.kafka.clients.admin.AdminClient.create(kafkaAdmin.getConfigurationProperties())) {
      var partitions = admin.describeTopics(List.of(topic)).allTopicNames().get().get(topic).partitions();
      var latest = new java.util.HashMap<org.apache.kafka.common.TopicPartition, org.apache.kafka.clients.admin.OffsetSpec>();
      partitions.forEach(p -> latest.put(new org.apache.kafka.common.TopicPartition(topic, p.partition()),
          org.apache.kafka.clients.admin.OffsetSpec.latest()));
      return admin.listOffsets(latest).all().get().values().stream().anyMatch(o -> o.offset() > 0);
    }
  }
}
