package com.shop.order.domain;

import static com.shop.order.domain.OrderStatus.CANCELLED;
import static com.shop.order.domain.OrderStatus.DELIVERED;
import static com.shop.order.domain.OrderStatus.EXPIRED;
import static com.shop.order.domain.OrderStatus.PAID;
import static com.shop.order.domain.OrderStatus.PENDING_PAYMENT;
import static com.shop.order.domain.OrderStatus.REFUNDED;
import static com.shop.order.domain.OrderStatus.SHIPPED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.common.exception.BusinessException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OrderTest {

  private static final ShippingAddress ADDRESS =
      new ShippingAddress("Asha Rao", "9876543210", "12 MG Road", null, "Bengaluru", "Karnataka", "560001");

  private static Order.OrderBuilder order() {
    return Order.builder().customerId(7L).customerSubject(UUID.randomUUID()).customerEmail("a@shop.test")
        .idempotencyKey("k").shippingAddress(ADDRESS);
  }

  @Test
  void statusesFollowTheDocumentedTable() {
    assertThat(PENDING_PAYMENT.next()).containsExactlyInAnyOrder(PAID, CANCELLED, EXPIRED);
    assertThat(PAID.next()).containsExactlyInAnyOrder(SHIPPED, CANCELLED, REFUNDED);
    assertThat(SHIPPED.next()).containsExactly(DELIVERED);
    assertThat(DELIVERED.next()).containsExactly(REFUNDED);
    assertThat(List.of(CANCELLED, EXPIRED, REFUNDED)).allMatch(s -> s.next().isEmpty());
  }

  @Test
  void totalIsTheExactSumOfItsLines() {
    Order order = order().line(new OrderLine(1L, "Shirt", null, new BigDecimal("33.33"), 3))
        .line(new OrderLine(2L, "Mug", "Blue", new BigDecimal("0.1"), 1)).build();
    assertThat(order.getTotal()).isEqualTo(new BigDecimal("100.09"));
    assertThat(order.getStatus()).isEqualTo(PENDING_PAYMENT);
    assertThat(order.getLines()).allMatch(l -> l.getOrder() == order).first()
        .extracting(OrderLine::getVariantLabel).isEqualTo("");
    assertThat(order.gateKey()).isEqualTo("7:k");
  }

  @ParameterizedTest
  @CsvSource({"COD,CANCELLED,REFUNDED", "RAZORPAY,REFUNDED,CANCELLED"})
  void onlyMoneyThatWasReceivedIsRefunded(String method, OrderStatus possible, OrderStatus refused) {
    Order order = order().line(new OrderLine(1L, "Shirt", "", BigDecimal.TEN, 1)).build();
    order.paidWith(method);
    order.moveTo(PAID);
    assertThatThrownBy(() -> order.moveTo(refused)).isInstanceOf(BusinessException.class);
    order.moveTo(possible);
    assertThat(order.getStatus()).isEqualTo(possible);
  }

  @Test
  void impossibleOrdersAndTransitionsAreRejected() {
    var empty = order();
    assertThatThrownBy(empty::build).isInstanceOf(BusinessException.class);
    var price = BigDecimal.TEN;
    assertThatThrownBy(() -> new OrderLine(1L, "Shirt", "", price, 0)).isInstanceOf(BusinessException.class);
    Order order = order().line(new OrderLine(1L, "Shirt", "", price, 1)).build();
    order.moveTo(CANCELLED);
    assertThatThrownBy(() -> order.moveTo(PAID)).hasMessage("An order that is CANCELLED cannot become PAID");
  }
}
