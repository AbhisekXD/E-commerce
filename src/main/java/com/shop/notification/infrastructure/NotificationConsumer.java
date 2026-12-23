package com.shop.notification.infrastructure;

import com.shop.common.messaging.EventDelivery;
import com.shop.common.messaging.Topics;
import com.shop.notification.application.NotificationService;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class NotificationConsumer {

  private static final String GROUP = "notification-service";

  private final EventDelivery delivery;
  private final NotificationService notifications;

  @KafkaListener(topics = {Topics.ORDERS, Topics.PAYMENTS}, groupId = GROUP)
  void on(ConsumerRecord<String, String> message) {
    delivery.deliver(GROUP, message, notifications::on);
  }
}
