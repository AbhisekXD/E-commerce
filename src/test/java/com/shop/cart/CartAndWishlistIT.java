package com.shop.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.support.AbstractIntegrationTest;
import com.shop.support.BuyerClient;
import com.shop.support.ShopFixtures;
import com.shop.support.TestShops;
import com.shop.support.TestShops.TestShop;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

class CartAndWishlistIT extends AbstractIntegrationTest {

  @Autowired MockMvc mvc;
  @Autowired ShopFixtures fixtures;
  private TestShop shop;
  private BuyerClient buyer;

  @BeforeEach
  void newBuyer() {
    shop = TestShops.create();
    buyer = BuyerClient.as(mvc, shop, "CUSTOMER");
  }

  @Test
  void addingTheSameItemAgainIncreasesItsQuantity() throws Exception {
    long shirt = fixtures.variant(shop, "499.00", 10);
    buyer.get("/api/cart").andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(0))
        .andExpect(jsonPath("$.data.lines").isEmpty()).andExpect(jsonPath("$.data.itemCount").value(0));

    buyer.addToCart(shirt, 1).andExpect(status().isOk());
    buyer.addToCart(shirt, 2).andExpect(status().isOk())
        .andExpect(jsonPath("$.data.version").value(2))
        .andExpect(jsonPath("$.data.lines.length()").value(1))
        .andExpect(jsonPath("$.data.lines[0].quantity").value(3))
        .andExpect(jsonPath("$.data.lines[0].stock").value("IN_STOCK"))
        .andExpect(jsonPath("$.data.subtotal").value(1497.0))
        .andExpect(jsonPath("$.data.itemCount").value(3));
  }

  @Test
  void anOutdatedTabCannotOverwriteTheCart() throws Exception {
    long shirt = fixtures.variant(shop, "499.00", 10);
    buyer.addToCart(shirt, 1);
    String url = "/api/cart/items/" + shirt;
    buyer.call(PATCH, url, "{\"quantity\":4,\"version\":1}").andExpect(status().isOk())
        .andExpect(jsonPath("$.data.version").value(2));
    buyer.call(PATCH, url, "{\"quantity\":2,\"version\":1}").andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"));
    buyer.call(DELETE, url, null).andExpect(status().isOk()).andExpect(jsonPath("$.data.lines").isEmpty());
    buyer.call(DELETE, url, null).andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(3));
    buyer.call(PATCH, url, "{\"quantity\":2,\"version\":3}").andExpect(status().isNotFound());
  }

  @Test
  void quantityIsLimitedByStockAndPerOrder() throws Exception {
    long few = fixtures.variant(shop, "499.00", 2);
    buyer.addToCart(few, 3).andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK")).andExpect(jsonPath("$.details.available").value(2));
    buyer.get("/api/cart").andExpect(jsonPath("$.data.lines").isEmpty());

    long many = fixtures.variant(shop, "10.00", 100);
    buyer.addToCart(many, 21).andExpect(status().isBadRequest());
    buyer.addToCart(many, 15);
    buyer.addToCart(many, 6).andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
    buyer.addToCart(Long.MAX_VALUE, 1).andExpect(status().isNotFound());
  }

  @Test
  void anItemTakenOffSaleStaysVisibleButIsNotCounted() throws Exception {
    long shirt = fixtures.variant(shop, "499.00", 10);
    buyer.addToCart(shirt, 1);
    ShopFixtures.database(db -> db.update("UPDATE product_variants SET active = false WHERE id = ?", shirt));

    buyer.get("/api/cart").andExpect(jsonPath("$.data.lines[0].sellable").value(false))
        .andExpect(jsonPath("$.data.subtotal").value(0.0)).andExpect(jsonPath("$.data.itemCount").value(0));
    buyer.addToCart(shirt, 1).andExpect(status().isUnprocessableEntity());
  }

  @Test
  void parallelAddsAreAllCounted() throws Exception {
    long shirt = fixtures.variant(shop, "499.00", 50);
    buyer.get("/api/me");
    try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
      var calls = IntStream.range(0, 10).mapToObj(i -> exec.submit(() ->
          buyer.addToCart(shirt, 1).andExpect(status().isOk()))).toList();
      for (var call : calls) {
        call.get();
      }
    }
    buyer.get("/api/cart").andExpect(jsonPath("$.data.lines[0].quantity").value(10));
  }

  @Test
  void eachBuyerAndEachShopHasItsOwnCartAndWishlist() throws Exception {
    long shirt = fixtures.variant(shop, "499.00", 10);
    buyer.addToCart(shirt, 1);
    buyer.call(PUT, "/api/wishlist/" + shirt, null).andExpect(status().isOk());

    var neighbour = BuyerClient.as(mvc, shop, "CUSTOMER");
    neighbour.get("/api/cart").andExpect(jsonPath("$.data.lines").isEmpty());
    neighbour.get("/api/wishlist").andExpect(jsonPath("$.data").isEmpty());
    var elsewhere = BuyerClient.as(mvc, TestShops.create(), "CUSTOMER");
    elsewhere.addToCart(shirt, 1).andExpect(status().isNotFound());
    elsewhere.call(PUT, "/api/wishlist/" + shirt, null).andExpect(status().isNotFound());
  }

  @Test
  void wishlistKeepsAnItemOnceAndMovesItToTheCart() throws Exception {
    long shirt = fixtures.variant(shop, "499.00", 3);
    long soldOut = fixtures.variant(shop, "899.00", 0);
    buyer.get("/api/wishlist").andExpect(jsonPath("$.data").isEmpty());
    buyer.call(PUT, "/api/wishlist/" + shirt, null);
    buyer.call(PUT, "/api/wishlist/" + shirt, null).andExpect(jsonPath("$.data.length()").value(1))
        .andExpect(jsonPath("$.data[0].stock").value("LOW_STOCK")).andExpect(jsonPath("$.data[0].addedAt").exists());
    buyer.call(PUT, "/api/wishlist/" + soldOut, null).andExpect(jsonPath("$.data[0].variantId").value(soldOut));

    buyer.call(POST, "/api/wishlist/" + shirt + "/move-to-cart", null).andExpect(status().isOk())
        .andExpect(jsonPath("$.data.lines[0].variantId").value(shirt));
    buyer.call(POST, "/api/wishlist/" + soldOut + "/move-to-cart", null).andExpect(status().isUnprocessableEntity());
    buyer.get("/api/wishlist").andExpect(jsonPath("$.data.length()").value(1))
        .andExpect(jsonPath("$.data[0].stock").value("OUT_OF_STOCK"));

    buyer.call(DELETE, "/api/wishlist/" + soldOut, null).andExpect(status().isNoContent());
    buyer.call(POST, "/api/wishlist/" + soldOut + "/move-to-cart", null).andExpect(status().isNotFound());
  }

  @Test
  void onlyBuyersHaveACart() throws Exception {
    BuyerClient.as(mvc, shop, "SHOP_ADMIN").get("/api/cart").andExpect(status().isForbidden());
    BuyerClient.as(mvc, shop, "SHOP_ADMIN").get("/api/wishlist").andExpect(status().isForbidden());
    assertThat(ShopFixtures.<Long>database(db -> db.queryForObject(
        "SELECT count(*) FROM carts WHERE tenant_id = ?", Long.class, shop.id().value()))).isZero();
  }
}
