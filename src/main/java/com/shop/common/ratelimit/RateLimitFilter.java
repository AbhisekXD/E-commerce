package com.shop.common.ratelimit;

import com.shop.common.exception.ErrorCode;
import com.shop.common.ratelimit.RateLimiter.Bucket;
import com.shop.common.security.AuthPrincipal;
import com.shop.common.security.ErrorWriter;
import com.shop.common.tenant.TenantContext;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Keeps one user, and one shop, from using up the platform. Runs after the token was matched to the
 * shop. Created by the security configuration, not a bean, so the container does not register it twice.
 */
public final class RateLimitFilter extends OncePerRequestFilter {

  static final String CHECKOUT_PATH = "/api/orders/checkout";
  private static final Duration SECOND = Duration.ofSeconds(1);
  private static final Duration MINUTE = Duration.ofMinutes(1);

  private final RateLimiter limiter;
  private final RateLimitProperties limits;
  private final ErrorWriter errors;
  private final ConcurrentHashMap<String, Bulkhead> checkouts = new ConcurrentHashMap<>();
  private final BulkheadConfig checkoutConfig;

  public RateLimitFilter(RateLimiter limiter, RateLimitProperties limits, ErrorWriter errors) {
    this.limiter = limiter;
    this.limits = limits;
    this.errors = errors;
    this.checkoutConfig = BulkheadConfig.custom()
        .maxConcurrentCalls(limits.concurrentCheckoutsPerTenant())
        .maxWaitDuration(Duration.ofMillis(500)).build();
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest req) {
    return !limits.enabled() || !TenantContext.CURRENT.isBound();
  }

  @Override
  protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
      throws ServletException, IOException {
    String tenant = TenantContext.require().toString();
    boolean checkout = "POST".equals(req.getMethod()) && CHECKOUT_PATH.equals(req.getRequestURI());

    Duration wait = limiter.tryConsume(buckets(tenant, checkout));
    if (wait.isPositive()) {
      res.setHeader("Retry-After", Long.toString(Math.max(1, wait.plusMillis(999).toSeconds())));
      errors.write(req, res, ErrorCode.RATE_LIMITED, null);
      return;
    }
    if (!checkout) {
      chain.doFilter(req, res);
      return;
    }
    Bulkhead bulkhead = checkouts.computeIfAbsent(tenant, t -> Bulkhead.of("checkout-" + t, checkoutConfig));
    if (!bulkhead.tryAcquirePermission()) {
      res.setHeader("Retry-After", "1");
      errors.write(req, res, ErrorCode.SERVICE_UNAVAILABLE, null);
      return;
    }
    try {
      chain.doFilter(req, res);
    } finally {
      bulkhead.onComplete();
    }
  }

  private ArrayList<Bucket> buckets(String tenant, boolean checkout) {
    String prefix = "t:{" + tenant + "}:rl:";
    var buckets = new ArrayList<Bucket>(3);
    buckets.add(new Bucket(prefix + "shop", limits.tenantPerSecond(), SECOND));
    var auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth != null && auth.getPrincipal() instanceof AuthPrincipal user) {
      buckets.add(new Bucket(prefix + "user:" + user.subject(), limits.userPerSecond(), SECOND));
      if (checkout) {
        buckets.add(new Bucket(prefix + "checkout:" + user.subject(), limits.checkoutPerMinute(), MINUTE));
      }
    }
    return buckets;
  }
}
