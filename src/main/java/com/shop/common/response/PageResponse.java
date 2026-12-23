package com.shop.common.response;

import java.util.List;
import lombok.Builder;
import org.springframework.data.domain.Page;

@Builder
public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages, boolean last) {

  public static <T> PageResponse<T> from(Page<T> p) {
    return PageResponse.<T>builder()
        .items(p.getContent())
        .page(p.getNumber())
        .size(p.getSize())
        .totalItems(p.getTotalElements())
        .totalPages(p.getTotalPages())
        .last(p.isLast())
        .build();
  }
}
