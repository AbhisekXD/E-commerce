package com.shop.catalog.application;

import java.util.Arrays;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.JpaSort;

public enum ProductSort {
  NEWEST(Sort.unsorted()),
  PRICE_ASC(JpaSort.unsafe("min(v.price)")),
  PRICE_DESC(JpaSort.unsafe(Sort.Direction.DESC, "min(v.price)"));

  /** For validating the query parameter. */
  public static final String PATTERN = "newest|price_asc|price_desc";

  private final Sort sort;

  ProductSort(Sort sort) {
    this.sort = sort;
  }

  public static ProductSort of(String value) {
    return Arrays.stream(values()).filter(s -> s.name().equalsIgnoreCase(value)).findFirst().orElse(NEWEST);
  }

  /** The id makes the order total, so no product repeats on or misses from the next page. */
  Sort sort() {
    return sort.and(JpaSort.unsafe(Sort.Direction.DESC, "p.id"));
  }
}
