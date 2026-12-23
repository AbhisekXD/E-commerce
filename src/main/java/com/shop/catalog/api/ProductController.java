package com.shop.catalog.api;

import com.shop.catalog.application.ProductCard;
import com.shop.catalog.application.ProductListService;
import com.shop.catalog.application.ProductPage;
import com.shop.catalog.application.ProductPageService;
import com.shop.catalog.application.ProductSort;
import com.shop.common.response.ApiResponse;
import com.shop.common.response.PageResponse;
import com.shop.common.util.PageUtils;
import com.shop.inventory.application.port.StockStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
class ProductController {

  private final ProductListService lists;
  private final ProductPageService pages;

  @GetMapping
  ApiResponse<PageResponse<ProductCard>> list(
      @RequestParam(required = false) Long category,
      @RequestParam(defaultValue = "newest") @Pattern(regexp = ProductSort.PATTERN) String sort,
      @RequestParam(defaultValue = "0") @PositiveOrZero int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(PageUtils.MAX_PAGE_SIZE) int size) {
    return ApiResponse.ok(lists.list(category, ProductSort.of(sort), page, size));
  }

  @GetMapping("/{slug}")
  ApiResponse<ProductPage> page(@PathVariable String slug) {
    return ApiResponse.ok(pages.get(slug));
  }

  @GetMapping("/{id}/stock")
  ApiResponse<Map<Long, StockStatus>> stock(@PathVariable Long id) {
    return ApiResponse.ok(pages.stock(id));
  }
}
