package com.ems.teachmate.analytics.infrastructure.messaging;

import com.ems.teachmate.analytics.application.port.in.StudentTwinIngestion;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "teachmate.events.kafka.enabled", havingValue = "true")
public class StudentTwinKafkaConsumer {
  private final ObjectMapper mapper;
  private final StudentTwinIngestion ingestion;

  @KafkaListener(
      topics = "${teachmate.events.kafka.topic}",
      groupId = "${teachmate.student-twin.consumer-group:student-twin-v1}",
      containerFactory = "studentTwinKafkaListenerContainerFactory")
  public void consume(String message) {
    ScoredEvent event;
    try {
      event = readEvent(message);
    } catch (RuntimeException failure) {
      throw new StudentTwinEventRejectedException();
    }
    if (event == null) return;
    try {
      ingestion.ingest(
          event.id(), event.workspace(), event.attempt(), event.version(), event.correlationId());
    } catch (AttemptException failure) {
      if (failure.error() != AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE) throw failure;
      log.warn(
          "Student Twin event skipped due to unavailable snapshot eventId={} workspaceId={} attemptId={} scoreVersion={} correlationId={}",
          event.id(),
          event.workspace(),
          event.attempt(),
          event.version(),
          event.correlationId());
    }
  }

  private ScoredEvent readEvent(String message) {
    JsonNode event = mapper.readTree(message);
    if (!"attempt.scored".equals(event.path("eventType").asString())) return null;
    JsonNode payload = event.path("payload");
    UUID attempt = uuid(event, "aggregateId");
    JsonNode version = payload.path("scoreVersion");
    if (!event.path("schemaVersion").isIntegralNumber()
        || event.path("schemaVersion").asInt() != 1
        || !"core-service".equals(event.path("producer").asString())
        || !attempt.equals(uuid(payload, "attemptId"))
        || !version.isIntegralNumber()
        || !version.canConvertToInt()
        || version.asInt() < 1) {
      throw new StudentTwinEventRejectedException();
    }
    String correlationId = event.path("correlationId").asString();
    if (correlationId == null || correlationId.isBlank())
      throw new StudentTwinEventRejectedException();
    return new ScoredEvent(
        uuid(event, "eventId"), uuid(event, "tenantId"), attempt, version.asInt(), correlationId);
  }

  private static UUID uuid(JsonNode node, String key) {
    return UUID.fromString(node.path(key).asString());
  }

  private record ScoredEvent(
      UUID id, UUID workspace, UUID attempt, int version, String correlationId) {}
}
