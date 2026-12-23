package com.shop.common.messaging;

import com.shop.common.event.DomainEvent;
import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs a consumer's work for one message: inside the message's shop, in a transaction, and only the
 * first time the group sees the event. Kafka may deliver a message again at any moment, and a crash
 * between an external write and the commit repeats that write, so handlers must still be repeatable.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EventDelivery {

  private final EventReader reader;
  private final ProcessedEvents processed;
  private final TransactionTemplate tx;

  public void deliver(String group, ConsumerRecord<String, String> message, Consumer<DomainEvent> handler) {
    UUID eventId = UUID.fromString(header(message, EventHeaders.EVENT_ID));
    TenantId tenant = tenantOf(message);
    DomainEvent event = reader.read(message.value());
    TenantContext.runAs(tenant, () -> tx.executeWithoutResult(status -> {
      if (processed.firstTime(group, eventId)) {
        handler.accept(event);
      } else {
        log.debug("{} already handled event {}", group, eventId);
      }
    }));
  }

  /**
   * For slow work that must not hold a transaction open and that recognises by itself when it is
   * already done. A repeated message reaches the handler again.
   */
  public void deliverRepeatable(ConsumerRecord<String, String> message, Consumer<DomainEvent> handler) {
    DomainEvent event = reader.read(message.value());
    TenantContext.runAs(tenantOf(message), () -> handler.accept(event));
  }

  private static TenantId tenantOf(ConsumerRecord<String, String> message) {
    return new TenantId(UUID.fromString(header(message, EventHeaders.TENANT_ID)));
  }

  private static String header(ConsumerRecord<String, String> message, String name) {
    var header = message.headers().lastHeader(name);
    if (header == null) {
      throw new IllegalArgumentException("Message without header " + name);
    }
    return new String(header.value(), StandardCharsets.UTF_8);
  }
}
