package com.shop.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.shop.common.security.ErrorWriter;
import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

  private static final TenantId SHOP = new TenantId(UUID.randomUUID());

  private final RateLimiter limiter = mock(RateLimiter.class);
  private final ErrorWriter errors =
      new ErrorWriter(JsonMapper.builder().findAndAddModules().build(), Clock.systemUTC());

  private RateLimitFilter filter(int concurrentCheckouts) {
    return new RateLimitFilter(limiter, new RateLimitProperties(true, 100, 2000, 10, concurrentCheckouts), errors);
  }

  private static MockHttpServletResponse call(RateLimitFilter filter, String method, String path,
      MockFilterChain chain) throws Exception {
    var response = new MockHttpServletResponse();
    TenantContext.callAs(SHOP, () -> {
      filter.doFilter(new MockHttpServletRequest(method, path), response, chain);
      return null;
    });
    return response;
  }

  @Test
  void overTheLimitIs429WithRetryAfterRoundedUp() throws Exception {
    when(limiter.tryConsume(any())).thenReturn(Duration.ofMillis(1200));
    var chain = new MockFilterChain();
    var response = call(filter(50), "GET", "/api/products", chain);

    assertThat(response.getStatus()).isEqualTo(429);
    assertThat(response.getHeader("Retry-After")).isEqualTo("2");
    assertThat(response.getContentAsString()).contains("RATE_LIMITED");
    assertThat(chain.getRequest()).isNull();
  }

  @Test
  void bucketsBelongToTheShop() throws Exception {
    when(limiter.tryConsume(any())).thenReturn(Duration.ZERO);
    var chain = new MockFilterChain();
    call(filter(50), "GET", "/api/products", chain);

    verify(limiter).tryConsume(argThat(b -> b.size() == 1 && b.getFirst().key().equals("t:{" + SHOP + "}:rl:shop")));
    assertThat(chain.getRequest()).isNotNull();
  }

  @Test
  void requestsWithoutShopAreNotLimited() throws Exception {
    var chain = new MockFilterChain();
    filter(50).doFilter(new MockHttpServletRequest("GET", "/actuator/health"), new MockHttpServletResponse(), chain);
    verifyNoInteractions(limiter);
    assertThat(chain.getRequest()).isNotNull();
  }

  @Test
  void checkoutIsRefusedWhenTheShopHasTooManyAtOnceAndWorksAgainAfterwards() throws Exception {
    when(limiter.tryConsume(any())).thenReturn(Duration.ZERO);
    var filter = filter(1);
    var inside = new CountDownLatch(1);
    var leave = new CountDownLatch(1);
    Thread first = Thread.ofVirtual().start(() -> TenantContext.runAs(SHOP, () -> {
      try {
        filter.doFilter(new MockHttpServletRequest("POST", "/api/orders/checkout"), new MockHttpServletResponse(),
            (req, res) -> {
              inside.countDown();
              try {
                leave.await(10, TimeUnit.SECONDS);
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              }
            });
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    }));
    assertThat(inside.await(5, TimeUnit.SECONDS)).isTrue();

    var refused = call(filter, "POST", "/api/orders/checkout", new MockFilterChain());
    assertThat(refused.getStatus()).isEqualTo(503);
    assertThat(refused.getHeader("Retry-After")).isEqualTo("1");

    leave.countDown();
    first.join();
    assertThat(call(filter, "POST", "/api/orders/checkout", new MockFilterChain()).getStatus()).isEqualTo(200);
  }

  @Test
  void withoutRedisRequestsPassAndRedisIsLeftAloneForAWhile() {
    var redis = mock(StringRedisTemplate.class, invocation -> {
      throw new QueryTimeoutException("down");
    });
    var broken = new RateLimiter(redis, Clock.systemUTC());
    var buckets = java.util.List.of(new RateLimiter.Bucket("k", 1, Duration.ofSeconds(1)));

    assertThat(broken.tryConsume(buckets)).isZero();
    assertThat(broken.tryConsume(buckets)).isZero();
    assertThat(org.mockito.Mockito.mockingDetails(redis).getInvocations()).hasSize(1);
  }
}
