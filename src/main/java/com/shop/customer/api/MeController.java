package com.shop.customer.api;

import com.shop.common.response.ApiResponse;
import com.shop.common.security.AuthPrincipal;
import com.shop.common.tenant.TenantContext;
import com.shop.common.util.SecurityUtils;
import com.shop.customer.application.CustomerResolver;
import com.shop.customer.application.ShopMembership;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
class MeController {

  private final CustomerResolver customers;
  private final ShopMembership membership;

  record MeResponse(Long customerId, String email, Set<String> roles) {}

  @GetMapping
  ApiResponse<MeResponse> me() {
    AuthPrincipal user = SecurityUtils.currentUser();
    return ApiResponse.ok(new MeResponse(customers.currentCustomerId(), user.email(), user.roles()));
  }

  /**
   * Called once by the Next.js server right after registration, when the token has no shop yet. The
   * token must be refreshed afterwards to carry the new tenant claim.
   */
  @PostMapping("/join")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasRole('CUSTOMER')")
  void join() {
    membership.join(SecurityUtils.currentUser().subject(), TenantContext.require());
  }
}
