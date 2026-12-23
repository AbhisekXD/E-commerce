package com.shop.order.application;

import com.shop.inventory.application.port.StockSummaryPort;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Figures for the seller's overview. Row-Level Security limits every query to the current shop. */
@Service
@RequiredArgsConstructor
public class SalesSummaryService {

  static final int DAYS = 14;

  private final JdbcClient jdbc;
  private final ObjectProvider<StockSummaryPort> stock;
  private final OrderProperties properties;
  private final Clock clock;

  public record Day(LocalDate date, BigDecimal revenue, long orders) {}

  /** {@code lowStockVariants} is null when the figure is not available. */
  public record Summary(long ordersToday, BigDecimal revenueToday, long pendingOrders, Long lowStockVariants,
      List<Day> revenueByDay) {}

  /** Counts confirmed orders (PAID, SHIPPED, DELIVERED) on the day they were placed. Days without sales are zero. */
  @Transactional(readOnly = true)
  public Summary summary() {
    var zone = properties.reportingZone();
    LocalDate today = LocalDate.ofInstant(clock.instant(), zone);
    LocalDate first = today.minusDays(DAYS - 1L);
    Map<LocalDate, Day> found = new HashMap<>();
    jdbc.sql("""
            SELECT (created_at AT TIME ZONE :zone)::date AS day, sum(total) AS revenue, count(*) AS orders
            FROM orders WHERE created_at >= :since AND status IN ('PAID','SHIPPED','DELIVERED') GROUP BY 1""")
        .param("zone", zone.getId())
        .param("since", Timestamp.from(first.atStartOfDay(zone).toInstant()))
        .query((rs, row) -> new Day(rs.getObject("day", LocalDate.class), rs.getBigDecimal("revenue"), rs.getLong("orders")))
        .list().forEach(d -> found.put(d.date(), d));
    List<Day> days = IntStream.range(0, DAYS).mapToObj(first::plusDays)
        .map(d -> found.getOrDefault(d, new Day(d, BigDecimal.ZERO, 0))).toList();
    long pending = jdbc.sql("SELECT count(*) FROM orders WHERE status = 'PENDING_PAYMENT'").query(Long.class).single();
    StockSummaryPort stockSummary = stock.getIfAvailable();
    return new Summary(days.getLast().orders(), days.getLast().revenue(), pending,
        stockSummary == null ? null : stockSummary.lowStockVariants(), days);
  }
}
