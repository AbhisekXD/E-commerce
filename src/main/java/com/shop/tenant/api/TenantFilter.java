package com.shop.tenant.api;

import com.shop.common.exception.ErrorCode;
import com.shop.common.security.ErrorWriter;
import com.shop.common.tenant.TenantContext;
import com.shop.tenant.application.TenantResolver;
import com.shop.tenant.domain.Tenant;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.web.filter.OncePerRequestFilter;

/** Binds the shop for the whole request. Runs before Spring Security, which compares it to the token. */
@RequiredArgsConstructor
class TenantFilter extends OncePerRequestFilter {

  static final String TENANT_HEADER = "X-Tenant-Id";
  static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";
  private static final List<String> WITHOUT_TENANT =
      List.of("/actuator", "/v3/api-docs", "/swagger-ui", "/api/platform/", "/api/internal/", "/api/payments/webhooks/");

  private final TenantResolver tenants;
  private final ErrorWriter errors;

  @Override
  protected boolean shouldNotFilter(HttpServletRequest req) {
    return WITHOUT_TENANT.stream().anyMatch(req.getRequestURI()::startsWith);
  }

  @Override
  protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
      throws ServletException, IOException {
    Optional<Tenant> tenant = tenants
        .resolve(req.getServerName(), req.getHeader(TENANT_HEADER), req.getHeader(INTERNAL_TOKEN_HEADER))
        .filter(Tenant::active);
    if (tenant.isEmpty()) {
      errors.write(req, res, ErrorCode.RESOURCE_NOT_FOUND, "Shop not found");
      return;
    }
    try {
      TenantContext.callAs(tenant.get().id(), () -> {
        chain.doFilter(req, res);
        return null;
      });
    } catch (ServletException | IOException | RuntimeException e) {
      throw e;
    } catch (Exception e) {
      throw new ServletException(e);
    }
  }
}
