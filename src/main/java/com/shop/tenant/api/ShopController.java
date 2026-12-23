package com.shop.tenant.api;

import com.shop.common.exception.NotFoundException;
import com.shop.common.response.ApiResponse;
import com.shop.common.tenant.TenantContext;
import com.shop.common.util.Preconditions;
import com.shop.tenant.application.TenantDirectory;
import com.shop.tenant.application.TenantResolver;
import com.shop.tenant.domain.Tenant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class ShopController {

  private final TenantDirectory directory;
  private final TenantResolver resolver;

  record ShopResponse(UUID id, String slug, String name, Map<String, Object> settings) {
    static ShopResponse of(Tenant t) {
      return new ShopResponse(t.id().value(), t.slug(), t.name(), t.settings());
    }
  }

  /** Name and theme of the current shop. */
  @GetMapping("/api/shop")
  ApiResponse<ShopResponse> current() {
    var id = TenantContext.require();
    return ApiResponse.ok(ShopResponse.of(Preconditions.requireFound(directory.findById(id), "Shop", id)));
  }

  /** Host lookup for the Next.js server, which then sends X-Tenant-Id on every call. */
  @GetMapping("/api/internal/shops")
  ApiResponse<ShopResponse> byHost(@RequestParam String host,
      @RequestHeader(name = TenantFilter.INTERNAL_TOKEN_HEADER, required = false) String token) {
    if (!resolver.trusted(token)) {
      throw new AccessDeniedException("Internal endpoint");
    }
    return ApiResponse.ok(resolver.resolveHost(host).filter(Tenant::active).map(ShopResponse::of)
        .orElseThrow(() -> new NotFoundException("Shop", host)));
  }
}
