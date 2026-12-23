package com.shop.platform.application;

import com.shop.platform.infrastructure.PlatformDatabase;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Totals over all shops. */
@Service
public class PlatformSummaryService {

  private final PlatformDatabase db;
  private final Clock clock;
  private final ZoneId zone;

  PlatformSummaryService(PlatformDatabase db, Clock clock,
      @Value("${app.orders.reporting-zone:Asia/Kolkata}") ZoneId zone) {
    this.db = db;
    this.clock = clock;
    this.zone = zone;
  }

  public record Summary(long shops, long activeShops, long ordersToday, BigDecimal revenueToday) {}

  public Summary summary() {
    var startOfDay = Timestamp.from(LocalDate.ofInstant(clock.instant(), zone).atStartOfDay(zone).toInstant());
    return db.jdbc().sql("""
        SELECT (SELECT count(*) FROM tenants) AS shops,
               (SELECT count(*) FROM tenants WHERE status = 'ACTIVE') AS active_shops,
               count(o.id) AS orders_today, coalesce(sum(o.total), 0) AS revenue_today
        FROM orders o WHERE o.created_at >= ? AND o.status IN ('PAID','SHIPPED','DELIVERED')""")
        .param(startOfDay)
        .query((rs, row) -> new Summary(rs.getLong("shops"), rs.getLong("active_shops"), rs.getLong("orders_today"),
            rs.getBigDecimal("revenue_today"))).single();
  }
}
