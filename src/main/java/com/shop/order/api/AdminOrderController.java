package com.shop.order.api;

import com.shop.common.response.ApiResponse;
import com.shop.common.response.PageResponse;
import com.shop.order.application.OrderResponse;
import com.shop.order.application.OrderService;
import com.shop.order.application.SalesSummaryService;
import com.shop.order.domain.OrderStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Seller side. Roles per path are set in SecurityConfig. */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
class AdminOrderController {

  private final OrderService orders;
  private final SalesSummaryService sales;

  record ChangeStatus(@NotNull OrderStatus status, boolean restock) {}

  @GetMapping("/orders")
  ApiResponse<PageResponse<OrderResponse>> list(@RequestParam(required = false) OrderStatus status,
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return ApiResponse.ok(orders.forSeller(status, page, size));
  }

  @GetMapping("/orders/{id}")
  ApiResponse<OrderResponse> get(@PathVariable Long id) {
    return ApiResponse.ok(orders.forSeller(id));
  }

  @PatchMapping("/orders/{id}/status")
  ApiResponse<OrderResponse> changeStatus(@PathVariable Long id, @Valid @RequestBody ChangeStatus request) {
    return ApiResponse.ok(orders.changeStatus(id, request.status(), request.restock()));
  }

  @GetMapping("/summary")
  ApiResponse<SalesSummaryService.Summary> summary() {
    return ApiResponse.ok(sales.summary());
  }
}
