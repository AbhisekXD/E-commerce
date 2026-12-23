package com.shop.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.shop.catalog.application.AdminProduct;
import com.shop.catalog.application.ProductAdminService;
import com.shop.media.application.ObjectStorage;
import com.shop.support.AbstractMessagingTest;
import com.shop.support.TestImages;
import com.shop.support.TestProducts;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class MediaIT extends AbstractMessagingTest {

  private static final HttpClient BROWSER = HttpClient.newHttpClient();

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired ProductAdminService products;
  @Autowired ObjectStorage storage;

  private TestShop shop;
  private RequestPostProcessor seller;
  private AdminProduct product;

  @BeforeEach
  void newProduct() {
    shop = TestShops.create();
    seller = TestShops.user(shop, UUID.randomUUID(), "SHOP_ADMIN");
    product = TestProducts.withStock(products, shop, "shirt", 5, 5);
  }

  private ResultActions send(String path, String body) throws Exception {
    return mvc.perform(post("/api/admin/media/" + path).with(shop.here()).with(seller)
        .contentType("application/json").content(body));
  }

  private JsonNode ticket(int size) throws Exception {
    return json.readTree(send("upload-url", """
        {"productId": %d, "fileName": "../../x.jpg", "contentType": "image/jpeg", "size": %d}"""
        .formatted(product.id(), size)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("data");
  }

  private static int put(JsonNode ticket, byte[] content) throws Exception {
    var request = HttpRequest.newBuilder(URI.create(ticket.get("url").asText()))
        .PUT(HttpRequest.BodyPublishers.ofByteArray(content));
    ticket.get("headers").properties().forEach(h -> request.header(h.getKey(), h.getValue().asText()));
    return BROWSER.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
  }

  private ResultActions confirm(String key, Long optionValueId) throws Exception {
    return send("confirm", "{\"productId\": %d, \"key\": \"%s\", \"optionValueId\": %s}"
        .formatted(product.id(), key, optionValueId));
  }

  private String upload(byte[] image) throws Exception {
    var ticket = ticket(image.length);
    assertThat(put(ticket, image)).isEqualTo(200);
    return ticket.get("key").asText();
  }

  private long id(ResultActions confirmed) throws Exception {
    return json.readTree(confirmed.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
        .at("/data/id").asLong();
  }

  @Test
  void imageTravelsFromTheBrowserToTheProductPage() throws Exception {
    byte[] photo = TestImages.image("jpg", 2000, 1000);
    long value = product.options().getFirst().values().getLast().id();
    String key = upload(photo);
    long id = id(confirm(key, value));
    assertThat(id(confirm(key, value))).as("confirming twice").isEqualTo(id);

    // Resizing starts when the event arrives through Kafka.
    await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> mvc.perform(get("/api/products/shirt").with(shop.here()))
        .andExpect(jsonPath("$.data.content.imagesByOptionValue['" + value + "'][0]").value(endsWith("-1600.jpg"))));
    mvc.perform(get("/api/products/shirt").with(shop.here()))
        .andExpect(jsonPath("$.data.content.images", hasSize(0)))
        .andExpect(jsonPath("$.data.content.imagesByOptionValue['" + value + "'][0]").value(endsWith("-1600.jpg")));
    mvc.perform(get("/api/products").with(shop.here()))
        .andExpect(jsonPath("$.data.items[0].imageUrl").value(endsWith("-1600.jpg")));
    String small = key.replace(".jpg", "-480.jpg");
    assertThat(storage.stat(small).orElseThrow().contentType()).isEqualTo("image/jpeg");
    assertThat(storage.stat(small).orElseThrow().size()).isLessThan(photo.length);

    mvc.perform(delete("/api/admin/media/" + id).with(shop.here()).with(seller)).andExpect(status().isNoContent());
    assertThat(storage.stat(key)).isEmpty();
    assertThat(storage.stat(small)).isEmpty();
    mvc.perform(get("/api/products").with(shop.here())).andExpect(jsonPath("$.data.items[0].imageUrl").isEmpty());
  }

  @Test
  void severalPhotosOfOneProductCanBeConfirmedAtTheSameTime() throws Exception {
    var keys = new ArrayList<String>();
    for (int i = 0; i < 6; i++) {
      keys.add(upload(TestImages.image("jpg", 700, 700)));
    }
    try (var sellers = Executors.newVirtualThreadPerTaskExecutor()) {
      var confirmed = keys.stream().map(key -> sellers.submit(() -> id(confirm(key, null)))).toList();
      for (var one : confirmed) {
        assertThat(one.get()).isPositive();
      }
    }
    mvc.perform(get("/api/admin/products/" + product.id()).with(shop.here()).with(seller))
        .andExpect(jsonPath("$.data.images", hasSize(6)));
  }

  @Test
  void signedUrlOnlyTakesTheAnnouncedFile() throws Exception {
    byte[] photo = TestImages.image("jpg", 20, 10);
    assertThat(put(ticket(photo.length + 1), photo)).as("different length").isEqualTo(403);
    var other = ticket(photo.length);
    ((ObjectNode) other.get("headers")).put("Content-Type", "text/html");
    assertThat(put(other, photo)).as("different type").isEqualTo(403);
  }

  @Test
  void onlyRealUploadsOfThisProductAreConfirmed() throws Exception {
    confirm("tenants/%s/products/%d/missing.jpg".formatted(shop.id(), product.id()), null).andExpect(status().isNotFound());
    confirm("tenants/%s/products/%d/a.jpg".formatted(UUID.randomUUID(), product.id()), null)
        .andExpect(status().isUnprocessableEntity());
    byte[] script = "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8);
    confirm(upload(script), null).andExpect(status().isUnprocessableEntity());

    var otherShop = TestShops.create();
    long foreignValue = TestProducts.withStock(products, otherShop, "shirt", 1).options().getFirst().values().getFirst().id();
    confirm(upload(TestImages.image("jpg", 20, 10)), foreignValue).andExpect(status().isUnprocessableEntity());
  }

  @Test
  void privateFilesCanBeReadThroughASignedUrl() throws Exception {
    String key = upload(TestImages.image("jpg", 20, 10));
    var request = HttpRequest.newBuilder(storage.presignDownload(key, Duration.ofMinutes(1))).build();
    assertThat(BROWSER.send(request, HttpResponse.BodyHandlers.ofByteArray()).statusCode()).isEqualTo(200);
  }
}
