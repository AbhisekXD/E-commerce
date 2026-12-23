package com.shop.common.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.common.event.DomainEvent;
import com.shop.common.event.EventPublisher;
import com.shop.common.tenant.TenantContext;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Stores the event in the business transaction, so it is sent if and only if the change commits. */
@Component
@RequiredArgsConstructor
class OutboxEventPublisher implements EventPublisher {

  private final JdbcClient jdbc;
  private final ObjectMapper json;
  private final ApplicationEventPublisher inProcess;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void publish(DomainEvent event) {
    jdbc.sql("""
            INSERT INTO outbox_events (tenant_id, topic, aggregate_id, event_type, payload, trace_id)
            VALUES (?, ?, ?, ?, ?::jsonb, ?)""")
        .params(TenantContext.require().value(), event.topic(), event.aggregateId(),
            event.getClass().getSimpleName(), write(event), MDC.get("traceId"))
        .update();
    // For the few listeners that must act before the commit is visible. Everyone else uses Kafka.
    inProcess.publishEvent(event);
  }

  private String write(DomainEvent event) {
    try {
      return json.writeValueAsString(event);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Event cannot be written as JSON: " + event.getClass().getSimpleName(), e);
    }
  }
}
