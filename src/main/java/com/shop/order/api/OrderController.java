package com.shop.order.api;

import com.shop.common.response.ApiResponse;
import com.shop.common.util.SecurityUtils;
import com.shop.customer.application.CustomerResolver;
import com.shop.order.application.CheckoutService;
import com.shop.order.application.OrderResponse;
import com.shop.order.application.OrderService;
import com.shop.order.domain.ShippingAddress;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
@PreAuthorize("hasRole('CUSTOMER')")
@RequiredArgsConstructor
class OrderController {

  private final CheckoutService checkout;
  private final OrderService orders;
  private final CustomerResolver customers;

  record Address(
      @NotBlank @Size(max = 120) String fullName,
      @NotBlank @Pattern(regexp = "(\\+91)?[6-9]\\d{9}", message = "must be an Indian mobile number") String phone,
      @NotBlank @Size(max = 200) String line1,
      @Size(max = 200) String line2,
      @NotBlank @Size(max = 80) String city,
      @NotBlank @Size(max = 80) String state,
      @NotBlank @Pattern(regexp = "[1-9]\\d{5}", message = "must be a 6-digit PIN code") String pincode) {

    ShippingAddress toDomain() {
      return new ShippingAddress(fullName.strip(), phone, line1.strip(),
          line2 == null || line2.isBlank() ? null : line2.strip(), city.strip(), state.strip(), pincode);
    }
  }

  record Checkout(@NotNull @Valid Address shippingAddress) {}

  @PostMapping("/checkout")
  @ResponseStatus(HttpStatus.CREATED)
  ApiResponse<OrderResponse> checkout(@RequestHeader("Idempotency-Key") @NotBlank @Size(max = 100) String key,
      @Valid @RequestBody Checkout request) {
    return ApiResponse.ok(checkout.checkout(customers.currentCustomerId(), SecurityUtils.currentUser(), key,
        request.shippingAddress().toDomain()));
  }

  @GetMapping
  ApiResponse<List<OrderResponse>> history(@RequestParam(required = false) Instant before,
      @RequestParam(required = false) Long beforeId, @RequestParam(defaultValue = "20") int limit) {
    return ApiResponse.ok(orders.history(customers.currentCustomerId(), before, beforeId, limit));
  }

  @GetMapping("/{id}")
  ApiResponse<OrderResponse> get(@PathVariable Long id) {
    return ApiResponse.ok(orders.forCustomer(customers.currentCustomerId(), id));
  }

  @PostMapping("/{id}/cancel")
  ApiResponse<OrderResponse> cancel(@PathVariable Long id) {
    return ApiResponse.ok(orders.cancel(customers.currentCustomerId(), id));
  }
}
