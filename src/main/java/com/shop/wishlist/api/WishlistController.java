package com.shop.wishlist.api;

import com.shop.cart.application.CartView;
import com.shop.common.response.ApiResponse;
import com.shop.customer.application.CustomerResolver;
import com.shop.wishlist.application.WishlistService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/wishlist")
@PreAuthorize("hasRole('CUSTOMER')")
@RequiredArgsConstructor
class WishlistController {

  private final WishlistService wishlist;
  private final CustomerResolver customers;

  @GetMapping
  ApiResponse<List<WishlistService.Item>> list() {
    return ApiResponse.ok(wishlist.list(customers.currentCustomerId()));
  }

  @PutMapping("/{variantId}")
  ApiResponse<List<WishlistService.Item>> add(@PathVariable Long variantId) {
    return ApiResponse.ok(wishlist.add(customers.currentCustomerId(), variantId));
  }

  @DeleteMapping("/{variantId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(@PathVariable Long variantId) {
    wishlist.remove(customers.currentCustomerId(), variantId);
  }

  @PostMapping("/{variantId}/move-to-cart")
  ApiResponse<CartView> moveToCart(@PathVariable Long variantId) {
    return ApiResponse.ok(wishlist.moveToCart(customers.currentCustomerId(), variantId));
  }
}
