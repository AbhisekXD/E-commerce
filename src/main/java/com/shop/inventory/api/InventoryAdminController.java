package com.shop.inventory.api;

import com.shop.common.response.ApiResponse;
import com.shop.common.response.PageResponse;
import com.shop.common.util.PageUtils;
import com.shop.inventory.application.InventoryAdminService;
import com.shop.inventory.application.InventoryAdminService.StockRow;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/inventory")
@RequiredArgsConstructor
class InventoryAdminController {

  private final InventoryAdminService inventory;

  record AdjustRequest(@NotNull @Min(-100_000) @Max(100_000) Integer delta, @NotBlank @Size(max = 200) String reason) {}

  @GetMapping
  ApiResponse<PageResponse<StockRow>> list(@RequestParam(defaultValue = "false") boolean lowStock,
                                           @RequestParam(defaultValue = "0") @PositiveOrZero int page,
                                           @RequestParam(defaultValue = "20") @Min(1) @Max(PageUtils.MAX_PAGE_SIZE) int size) {
    return ApiResponse.ok(inventory.list(lowStock, page, size));
  }

  @PostMapping("/{variantId}/adjust")
  ApiResponse<StockRow> adjust(@PathVariable Long variantId, @Valid @RequestBody AdjustRequest request) {
    return ApiResponse.ok(inventory.adjust(variantId, request.delta(), request.reason()));
  }
}
