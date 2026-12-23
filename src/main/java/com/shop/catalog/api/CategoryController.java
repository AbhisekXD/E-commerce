package com.shop.catalog.api;

import com.shop.catalog.application.CategoryService;
import com.shop.catalog.application.CategoryService.CategoryView;
import com.shop.common.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class CategoryController {

  private final CategoryService categories;

  record CategoryRequest(@NotBlank @Size(max = 120) String name) {}

  @GetMapping("/api/categories")
  ApiResponse<List<CategoryView>> list() {
    return ApiResponse.ok(categories.list());
  }

  @PostMapping("/api/admin/categories")
  @ResponseStatus(HttpStatus.CREATED)
  ApiResponse<CategoryView> create(@Valid @RequestBody CategoryRequest request) {
    return ApiResponse.ok(categories.create(request.name()));
  }

  @PatchMapping("/api/admin/categories/{id}")
  ApiResponse<CategoryView> rename(@PathVariable Long id, @Valid @RequestBody CategoryRequest request) {
    return ApiResponse.ok(categories.rename(id, request.name()));
  }

  @DeleteMapping("/api/admin/categories/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@PathVariable Long id) {
    categories.delete(id);
  }
}
