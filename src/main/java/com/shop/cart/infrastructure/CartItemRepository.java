package com.shop.cart.infrastructure;

import com.shop.cart.domain.CartItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

  List<CartItem> findByCustomerIdOrderById(Long customerId);

  Optional<CartItem> findByCustomerIdAndVariantId(Long customerId, Long variantId);
}
