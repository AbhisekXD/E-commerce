package com.shop.common.security;

import com.shop.common.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * A token is only valid in the shop it was issued for. Sits behind ExceptionTranslationFilter, so
 * the exception becomes a 403; thrown from the token converter it would surface as a 500.
 */
final class TenantTokenFilter extends OncePerRequestFilter {

  static final String JOIN_PATH = "/api/me/join";

  @Override
  protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
      throws ServletException, IOException {
    if (TenantContext.CURRENT.isBound()
        && SecurityContextHolder.getContext().getAuthentication() instanceof PrincipalJwtAuthentication auth) {
      String tokenTenant = auth.tenant();
      boolean joining = tokenTenant == null && JOIN_PATH.equals(req.getRequestURI());
      if (!joining && !TenantContext.require().toString().equals(tokenTenant)) {
        throw new AccessDeniedException("Token belongs to another shop");
      }
    }
    chain.doFilter(req, res);
  }
}
