package com.shop.common.event;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** In-process stand-in until the transactional outbox replaces it. */
@Component
@RequiredArgsConstructor
class LocalEventPublisher implements EventPublisher {

  private final ApplicationEventPublisher publisher;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void publish(DomainEvent event) {
    publisher.publishEvent(event);
  }
}
