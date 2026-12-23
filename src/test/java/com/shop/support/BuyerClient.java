package com.shop.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.shop.support.TestShops.TestShop;
import java.util.UUID;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** One logged-in user of a shop, talking to the API over HTTP. */
public record BuyerClient(MockMvc mvc, TestShop shop, UUID subject, RequestPostProcessor login) {

  public static final String ADDRESS = """
      {"shippingAddress":{"fullName":"Asha Rao","phone":"9876543210","line1":"12 MG Road","city":"Bengaluru",
      "state":"Karnataka","pincode":"560001"}}""";

  public static BuyerClient as(MockMvc mvc, TestShop shop, String role) {
    UUID subject = UUID.randomUUID();
    return new BuyerClient(mvc, shop, subject, TestShops.user(shop, subject, role));
  }

  public ResultActions call(HttpMethod method, String url, String body) throws Exception {
    var request = MockMvcRequestBuilders.request(method, url).with(shop.here()).with(login);
    if (body != null) {
      request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
    return mvc.perform(request);
  }

  public ResultActions get(String url) throws Exception {
    return call(HttpMethod.GET, url, null);
  }

  public ResultActions addToCart(long variantId, int quantity) throws Exception {
    return call(HttpMethod.POST, "/api/cart/items", "{\"variantId\":%d,\"quantity\":%d}".formatted(variantId, quantity));
  }

  public ResultActions checkout(String key) throws Exception {
    return mvc.perform(post("/api/orders/checkout").with(shop.here()).with(login).header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON).content(ADDRESS));
  }

  /** Buys the item up to the point where payment is due and returns the order id. */
  public long placeOrder(long variantId, int quantity) throws Exception {
    addToCart(variantId, quantity);
    return id(checkout(UUID.randomUUID().toString()));
  }

  public ResultActions pay(long orderId, String method) throws Exception {
    return call(HttpMethod.POST, "/api/payments/%d/start".formatted(orderId), "{\"method\":\"%s\"}".formatted(method));
  }

  public static long id(ResultActions result) throws Exception {
    return ((Number) read(result, "$.data.id")).longValue();
  }

  public static <T> T read(ResultActions result, String path) throws Exception {
    return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
  }
}
