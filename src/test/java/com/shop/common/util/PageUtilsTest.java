package com.shop.common.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.SliceImpl;
import org.springframework.data.domain.Sort;

class PageUtilsTest {

  @Test
  void capsTheSizeAndKeepsPageAndSort() {
    var sort = Sort.by("name");
    assertThat(PageUtils.safe(PageRequest.of(3, 1_000_000, sort))).isEqualTo(PageRequest.of(3, 100, sort));
  }

  @Test
  void leavesReasonableRequestsAlone() {
    var page = PageRequest.of(2, 20);
    assertThat(PageUtils.safe(page)).isEqualTo(page);
  }

  @Test
  void unpagedBecomesOneFullPage() {
    assertThat(PageUtils.safe(Pageable.unpaged())).isEqualTo(PageRequest.of(0, PageUtils.MAX_PAGE_SIZE));
  }

  @Test
  void visitsEveryPageOnce() {
    var data = List.of(1, 2, 3, 4, 5);
    var seen = new ArrayList<List<Integer>>();
    PageUtils.forEachPage(p -> slice(data, p), 2, seen::add);
    assertThat(seen).containsExactly(List.of(1, 2), List.of(3, 4), List.of(5));
  }

  @Test
  void emptySourceNeverCallsTheSink() {
    var seen = new ArrayList<List<Integer>>();
    PageUtils.forEachPage(p -> slice(List.<Integer>of(), p), 2, seen::add);
    assertThat(seen).isEmpty();
  }

  private static <T> Slice<T> slice(List<T> data, Pageable p) {
    int from = (int) Math.min(p.getOffset(), data.size());
    int to = Math.min(from + p.getPageSize(), data.size());
    return new SliceImpl<>(data.subList(from, to), p, to < data.size());
  }
}
