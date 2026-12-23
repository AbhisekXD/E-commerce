package com.shop.platform.api;

import com.shop.common.response.ApiResponse;
import com.shop.common.response.PageResponse;
import com.shop.common.util.PageUtils;
import com.shop.platform.application.TenantAdminService;
import com.shop.platform.application.TenantAdminService.ShopSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/platform/tenants")
@RequiredArgsConstructor
class PlatformTenantController {

  /** The platform's own subdomains; a shop with such a name could never be reached. */
  private static final String PLATFORM_HOSTS = "(?!(www|api|auth|media|admin|live|static)$).*";

  private final TenantAdminService shops;

  record CreateShop(
      @NotBlank @Size(max = 60) @Pattern(regexp = "[a-z0-9]([a-z0-9-]*[a-z0-9])?", message = "use a-z, 0-9 and -")
      @Pattern(regexp = PLATFORM_HOSTS, message = "this name is reserved") String slug,
      @NotBlank @Size(max = 120) String name,
      @NotNull @Pattern(regexp = "BASIC|PRO|ENTERPRISE") String plan) {}

  record ChangeStatus(@NotNull Boolean active) {}

  @GetMapping
  ApiResponse<PageResponse<ShopSummary>> list(Pageable page) {
    Pageable safe = PageUtils.safe(page);
    return ApiResponse.ok(PageResponse.from(
        new PageImpl<>(shops.list(safe.getPageNumber(), safe.getPageSize()), safe, shops.count())));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  ApiResponse<ShopSummary> create(@Valid @RequestBody CreateShop r) {
    return ApiResponse.ok(shops.create(r.slug(), r.name(), r.plan()));
  }

  @PatchMapping("/{id}/status")
  ApiResponse<ShopSummary> status(@PathVariable UUID id, @Valid @RequestBody ChangeStatus r) {
    return ApiResponse.ok(shops.setStatus(id, r.active()));
  }
}
