package com.shop.platform.application;

import com.shop.platform.infrastructure.PlatformDatabase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Keeps the event tables small. */
@Component
@RequiredArgsConstructor
@Slf4j
public class EventHousekeeping {

  private static final int OUTBOX_DAYS = 7;
  /** Longer than the longest topic retention (30 days), so a replayed message is still recognised. */
  private static final int PROCESSED_DAYS = 35;

  private final PlatformDatabase db;

  @Scheduled(cron = "0 30 3 * * *")
  @SchedulerLock(name = "event-housekeeping", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
  public void purge() {
    int sent = db.jdbc().sql("DELETE FROM outbox_events WHERE published_at < now() - make_interval(days => ?)")
        .param(OUTBOX_DAYS).update();
    int handled = db.jdbc().sql("DELETE FROM processed_events WHERE processed_at < now() - make_interval(days => ?)")
        .param(PROCESSED_DAYS).update();
    log.info("Purged {} published and {} handled events", sent, handled);
  }
}
