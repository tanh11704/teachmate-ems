package com.ems.teachmate.notification.infrastructure.messaging;

import com.ems.teachmate.notification.application.port.in.AssignmentNotificationConsumer;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "teachmate.events.kafka.enabled", havingValue = "true")
public class AssignmentNotificationKafkaConsumer {
  private final ObjectMapper mapper;
  private final AssignmentNotificationConsumer consumer;

  @KafkaListener(
      topics = "${teachmate.events.kafka.topic}",
      groupId = "${teachmate.notification.consumer-group:assignment-notification-v1}",
      containerFactory = "notificationKafkaListenerContainerFactory")
  public void consume(String message) {
    try {
      apply(message);
    } catch (RuntimeException exception) {
      throw new NotificationEventRejectedException();
    }
  }

  private void apply(String message) {
    JsonNode event = mapper.readTree(message);
    if (!"assessment.assigned".equals(event.path("eventType").asString())) return;
    if (event.path("schemaVersion").asInt() != 1
        || !"core-service".equals(event.path("producer").asString()))
      throw new IllegalArgumentException("Phiên bản sự kiện thông báo không hợp lệ.");
    JsonNode payload = event.path("payload");
    UUID assessmentId = uuid(event, "aggregateId");
    if (!assessmentId.equals(uuid(payload, "assessmentId")))
      throw new IllegalArgumentException("Phạm vi sự kiện thông báo không hợp lệ.");
    consumer.consume(
        uuid(event, "eventId"),
        uuid(event, "tenantId"),
        assessmentId,
        uuid(payload, "assignmentId"),
        uuid(payload, "assignedBy"),
        event.path("correlationId").asString());
  }

  private static UUID uuid(JsonNode node, String key) {
    return UUID.fromString(node.path(key).asString());
  }
}
