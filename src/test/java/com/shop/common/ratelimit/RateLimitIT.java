package com.shop.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.common.ratelimit.RateLimiter.Bucket;
import com.shop.support.AbstractIntegrationTest;
import com.shop.support.TestShops;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

class RateLimitIT extends AbstractIntegrationTest {

  @Autowired MockMvc mvc;
  @Autowired RateLimiter limiter;

  @Test
  void bucketEmptiesAndTellsHowLongToWait() {
    var bucket = List.of(new Bucket("test:" + UUID.randomUUID(), 2, Duration.ofMinutes(1)));
    assertThat(limiter.tryConsume(bucket)).isZero();
    assertThat(limiter.tryConsume(bucket)).isZero();
    assertThat(limiter.tryConsume(bucket)).isBetween(Duration.ofSeconds(20), Duration.ofSeconds(30));
  }

  @Test
  void refusedRequestUsesNoTokensOfTheOtherBucket() {
    String tag = "{" + UUID.randomUUID() + "}";
    var small = new Bucket(tag + "small", 1, Duration.ofMinutes(1));
    var large = new Bucket(tag + "large", 2, Duration.ofMinutes(1));
    assertThat(limiter.tryConsume(List.of(small, large))).isZero();
    assertThat(limiter.tryConsume(List.of(small, large))).isPositive();
    assertThat(limiter.tryConsume(List.of(large))).isZero();
  }

  @Test
  void eleventhCheckoutInAMinuteIsRefusedForThatUserOnly() throws Exception {
    var shop = TestShops.create();
    var busy = TestShops.user(shop, UUID.randomUUID(), "CUSTOMER");
    for (int i = 0; i < 10; i++) {
      assertThat(mvc.perform(post("/api/orders/checkout").with(shop.here()).with(busy)).andReturn().getResponse()
          .getStatus()).isNotEqualTo(429);
    }
    mvc.perform(post("/api/orders/checkout").with(shop.here()).with(busy)).andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    assertThat(mvc.perform(post("/api/orders/checkout").with(shop.here())
        .with(TestShops.user(shop, UUID.randomUUID(), "CUSTOMER"))).andReturn().getResponse().getStatus())
        .isNotEqualTo(429);
  }

  @Test
  void specIsPublicAndDocumentsTheErrorShape() throws Exception {
    mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
        .andExpect(jsonPath("$.paths['/api/me'].get.responses['429'].content['application/json'].schema.$ref")
            .value("#/components/schemas/ErrorResponse"))
        .andExpect(jsonPath("$.components.schemas.ErrorResponse.properties.code").exists());
  }
}
