package com.shop.payment.api;

import com.shop.common.response.ApiResponse;
import com.shop.customer.application.CustomerResolver;
import com.shop.payment.application.PaymentIntent;
import com.shop.payment.application.PaymentService;
import com.shop.payment.domain.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
@PreAuthorize("hasRole('CUSTOMER')")
@RequiredArgsConstructor
class PaymentController {

  private final PaymentService payments;
  private final CustomerResolver customers;

  record Start(@NotNull PaymentMethod method) {}

  /** Methods this shop can take right now. */
  @GetMapping("/methods")
  ApiResponse<List<PaymentMethod>> methods() {
    return ApiResponse.ok(payments.methods());
  }

  @PostMapping("/{orderId}/start")
  ApiResponse<PaymentIntent> start(@PathVariable Long orderId, @Valid @RequestBody Start request) {
    return ApiResponse.ok(payments.start(customers.currentCustomerId(), orderId, request.method()));
  }
}
