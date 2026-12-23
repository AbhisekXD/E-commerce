package com.shop.common.response;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class ResponsesTest {

  @Test
  void okWrapsData() {
    var r = ApiResponse.ok("x");
    assertThat(r.success()).isTrue();
    assertThat(r.message()).isEqualTo("OK");
    assertThat(r.data()).isEqualTo("x");
    assertThat(r.timestamp()).isNotNull();
  }

  @Test
  void pageMetadataIsCopied() {
    var r = PageResponse.from(new PageImpl<>(List.of("c", "d"), PageRequest.of(1, 2), 5));
    assertThat(r).isEqualTo(new PageResponse<>(List.of("c", "d"), 1, 2, 5, 3, false));
  }

  @Test
  void emptyPageIsLast() {
    var r = PageResponse.from(Page.empty(PageRequest.of(0, 20)));
    assertThat(r.items()).isEmpty();
    assertThat(r.totalPages()).isZero();
    assertThat(r.last()).isTrue();
  }

  @Test
  void errorResponseDefaultsToNoFieldErrors() {
    assertThat(ErrorResponse.builder().code("X").build().fieldErrors()).isEmpty();
  }
}
