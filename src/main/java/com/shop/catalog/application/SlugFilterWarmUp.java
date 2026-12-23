package com.shop.catalog.application;

import com.shop.catalog.infrastructure.ProductRepository;
import com.shop.catalog.infrastructure.ProductRepository.SlugRow;
import com.shop.common.bloom.MembershipFilter;
import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import com.shop.tenant.application.TenantDirectory;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Fills each shop's product slug filter once. A new shop, or a Redis that lost its data, is noticed
 * on the next run; until then the filter answers "maybe". Slugs created meanwhile are added by the
 * catalog's own listener, so the filter is complete when it is marked ready.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SlugFilterWarmUp {

  private static final int PAGE = 5_000;

  private final TenantDirectory tenants;
  private final ProductRepository products;
  private final MembershipFilter slugs;

  @Scheduled(initialDelayString = "PT5S", fixedDelayString = "PT5M")
  @SchedulerLock(name = "slug-filter-warm-up", lockAtMostFor = "PT10M")
  public void fillMissing() {
    for (TenantId shop : tenants.allIds()) {
      try {
        TenantContext.runAs(shop, this::fillIfMissing);
      } catch (RuntimeException e) {
        log.warn("Slug filter of shop {} not filled, trying again later: {}", shop, e.getMessage());
      }
    }
  }

  private void fillIfMissing() {
    if (slugs.isReady()) {
      return;
    }
    long lastId = 0;
    List<SlugRow> page;
    do {
      page = products.findSlugsAfter(lastId, Limit.of(PAGE));
      if (!page.isEmpty()) {
        slugs.add(page.stream().map(SlugRow::slug).toList());
        lastId = page.getLast().id();
      }
    } while (page.size() == PAGE);
    slugs.markReady();
  }
}
