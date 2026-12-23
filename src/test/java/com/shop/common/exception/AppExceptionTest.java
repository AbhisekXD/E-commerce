package com.shop.common.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AppExceptionTest {

  private static final class Custom extends BusinessException {
    Custom(String message, Map<String, Object> details) {
      super(ErrorCode.INSUFFICIENT_STOCK, message, details);
    }
  }

  @Test
  void notFoundCarriesEntityAndId() {
    var ex = new NotFoundException("Order", 7L);
    assertThat(ex).hasMessage("Order 7 not found");
    assertThat(ex.getCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    assertThat(ex.getDetails()).containsEntry("entity", "Order").containsEntry("id", 7L);
  }

  @Test
  void nullIdAndValueDoNotHideTheRealError() {
    assertThat(new NotFoundException("Order", null).getDetails()).containsEntry("id", "null");
    assertThat(new DuplicateResourceException("slug", null).getDetails()).containsEntry("slug", "null");
  }

  @Test
  void duplicateNamesTheField() {
    var ex = new DuplicateResourceException("sku", "TS-1");
    assertThat(ex).hasMessage("sku already exists");
    assertThat(ex.getCode()).isEqualTo(ErrorCode.DUPLICATE_RESOURCE);
    assertThat(ex.getDetails()).containsEntry("sku", "TS-1");
  }

  @Test
  void businessExceptionHasEmptyDetails() {
    var ex = new BusinessException("Cart is empty");
    assertThat(ex.getCode()).isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    assertThat(ex.getDetails()).isEmpty();
  }

  @Test
  void missingMessageFallsBackToTheCode() {
    assertThat(new Custom(null, null)).hasMessage("Not enough stock");
  }

  @Test
  void detailsAreCopiedAndReadOnly() {
    var source = new HashMap<String, Object>(Map.of("available", 1));
    var details = new Custom("x", source).getDetails();
    source.put("available", 99);
    assertThat(details).containsEntry("available", 1);
    assertThatExceptionOfType(UnsupportedOperationException.class).isThrownBy(() -> details.put("k", "v"));
  }
}
