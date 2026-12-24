package com.shop.catalog.api;

import com.shop.catalog.application.AdminProduct;
import com.shop.catalog.application.AdminProduct.AdminProductRow;
import com.shop.catalog.application.AdminProduct.AdminVariant;
import com.shop.catalog.application.ProductAdminService;
import com.shop.catalog.application.ProductCommands.AddVariants;
import com.shop.catalog.application.ProductCommands.CreateProduct;
import com.shop.catalog.application.ProductCommands.UpdateProduct;
import com.shop.catalog.application.ProductCommands.UpdateVariant;
import com.shop.common.response.ApiResponse;
import com.shop.common.response.PageResponse;
import com.shop.common.util.PageUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
class ProductAdminController {

  private final ProductAdminService products;

  @GetMapping("/products")
  ApiResponse<PageResponse<AdminProductRow>> list(
      @RequestParam(required = false) @Size(max = 100) String q,
      @RequestParam(defaultValue = "0") @PositiveOrZero int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(PageUtils.MAX_PAGE_SIZE) int size) {
    return ApiResponse.ok(products.list(q, page, size));
  }

  @GetMapping("/products/{id}")
  ApiResponse<AdminProduct> get(@PathVariable Long id) {
    return ApiResponse.ok(products.get(id));
  }

  @PostMapping("/products")
  @ResponseStatus(HttpStatus.CREATED)
  ApiResponse<AdminProduct> create(@Valid @RequestBody CreateProduct request) {
    return ApiResponse.ok(products.create(request));
  }

  @PatchMapping("/products/{id}")
  ApiResponse<AdminProduct> update(@PathVariable Long id, @Valid @RequestBody UpdateProduct request) {
    return ApiResponse.ok(products.update(id, request));
  }

  @DeleteMapping("/products/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@PathVariable Long id) {
    products.delete(id);
  }

  @PostMapping("/products/{id}/variants")
  @ResponseStatus(HttpStatus.CREATED)
  ApiResponse<AdminProduct> addVariants(@PathVariable Long id, @Valid @RequestBody AddVariants request) {
    return ApiResponse.ok(products.addVariants(id, request));
  }

  @PatchMapping("/variants/{id}")
  ApiResponse<AdminVariant> updateVariant(@PathVariable Long id, @Valid @RequestBody UpdateVariant request) {
    return ApiResponse.ok(products.updateVariant(id, request));
  }
}
