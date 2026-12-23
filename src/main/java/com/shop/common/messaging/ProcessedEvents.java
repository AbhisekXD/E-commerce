package com.shop.common.messaging;

import com.shop.common.tenant.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Remembers which events a consumer group has handled. */
@Component
@RequiredArgsConstructor
class ProcessedEvents {

  private final JdbcClient jdbc;

  /** Undone together with the caller's transaction, so a failed event is not counted as handled. */
  boolean firstTime(String group, UUID eventId) {
    return jdbc.sql("""
            INSERT INTO processed_events (tenant_id, consumer_group, event_id) VALUES (?, ?, ?)
            ON CONFLICT DO NOTHING""")
        .params(TenantContext.require().value(), group, eventId).update() == 1;
  }
}
