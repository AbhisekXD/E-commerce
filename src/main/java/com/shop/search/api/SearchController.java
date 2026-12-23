package com.shop.search.api;

import com.shop.catalog.application.port.ProductCardPort.ProductCard;
import com.shop.common.response.ApiResponse;
import com.shop.common.response.PageResponse;
import com.shop.common.util.PageUtils;
import com.shop.search.application.ProductSearchService;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class SearchController {

  private final ProductSearchService search;

  @GetMapping("/api/search")
  ApiResponse<PageResponse<ProductCard>> search(@RequestParam(defaultValue = "") @Size(max = 200) String q,
      @RequestParam(required = false) Long category, Pageable page) {
    return ApiResponse.ok(PageResponse.from(search.search(q.strip(), category, PageUtils.safe(page))));
  }
}
