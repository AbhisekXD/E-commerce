package com.shop.cart.api;

import com.shop.cart.application.CartService;
import com.shop.cart.application.CartView;
import com.shop.cart.domain.CartItem;
import com.shop.common.response.ApiResponse;
import com.shop.customer.application.CustomerResolver;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cart")
@PreAuthorize("hasRole('CUSTOMER')")
@RequiredArgsConstructor
class CartController {

  private final CartService cart;
  private final CustomerResolver customers;

  record AddItem(@NotNull Long variantId, @NotNull @Min(1) @Max(CartItem.MAX_QUANTITY) Integer quantity) {}

  record ChangeItem(@NotNull @Min(1) @Max(CartItem.MAX_QUANTITY) Integer quantity, @NotNull Long version) {}

  @GetMapping
  ApiResponse<CartView> view() {
    return ApiResponse.ok(cart.view(customers.currentCustomerId()));
  }

  @PostMapping("/items")
  ApiResponse<CartView> add(@Valid @RequestBody AddItem r) {
    return ApiResponse.ok(cart.add(customers.currentCustomerId(), r.variantId(), r.quantity()));
  }

  @PatchMapping("/items/{variantId}")
  ApiResponse<CartView> change(@PathVariable Long variantId, @Valid @RequestBody ChangeItem r) {
    return ApiResponse.ok(cart.changeQuantity(customers.currentCustomerId(), variantId, r.quantity(), r.version()));
  }

  @DeleteMapping("/items/{variantId}")
  ApiResponse<CartView> remove(@PathVariable Long variantId) {
    return ApiResponse.ok(cart.remove(customers.currentCustomerId(), variantId));
  }
}
