package com.shop.common.util;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public final class PageUtils {

  public static final int MAX_PAGE_SIZE = 100;

  private PageUtils() {
    throw new AssertionError("utility class");
  }

  /** Stops clients asking for 1,000,000 rows. An unpaged request becomes the first full page. */
  public static Pageable safe(Pageable p) {
    if (p.isUnpaged()) {
      return PageRequest.of(0, MAX_PAGE_SIZE, p.getSort());
    }
    return PageRequest.of(p.getPageNumber(), Math.min(p.getPageSize(), MAX_PAGE_SIZE), p.getSort());
  }

  /** Streams a whole table page by page without holding it in memory. */
  public static <T> void forEachPage(Function<Pageable, Slice<T>> fetch, int size, Consumer<List<T>> sink) {
    Pageable page = PageRequest.of(0, size);
    Slice<T> slice;
    do {
      slice = fetch.apply(page);
      if (slice.hasContent()) {
        sink.accept(slice.getContent());
      }
      page = slice.nextPageable();
    } while (slice.hasNext());
  }
}
