package com.shop.platform.application;

import com.shop.common.bloom.MembershipFilter;
import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import com.shop.platform.infrastructure.PlatformDatabase;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.dao.DataAccessException;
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

  private final PlatformDatabase db;
  private final MembershipFilter slugs;

  private record Slug(long id, String slug) {}

  @Scheduled(initialDelayString = "PT5S", fixedDelayString = "PT5M")
  @SchedulerLock(name = "slug-filter-warm-up", lockAtMostFor = "PT10M")
  public void fillMissing() {
    List<UUID> shops = db.jdbc().sql("SELECT id FROM tenants WHERE status = 'ACTIVE'").query(UUID.class).list();
    try {
      shops.forEach(shop -> TenantContext.runAs(new TenantId(shop), () -> fillIfMissing(shop)));
    } catch (DataAccessException e) {
      log.warn("Slug filters not filled, trying again later: {}", e.getMessage());
    }
  }

  private void fillIfMissing(UUID shop) {
    if (slugs.isReady()) {
      return;
    }
    long lastId = 0;
    List<Slug> page;
    do {
      page = db.jdbc().sql("SELECT id, slug FROM products WHERE tenant_id = ? AND id > ? ORDER BY id LIMIT ?")
          .params(shop, lastId, PAGE).query(Slug.class).list();
      if (!page.isEmpty()) {
        slugs.add(page.stream().map(Slug::slug).toList());
        lastId = page.getLast().id();
      }
    } while (page.size() == PAGE);
    slugs.markReady();
  }
}
