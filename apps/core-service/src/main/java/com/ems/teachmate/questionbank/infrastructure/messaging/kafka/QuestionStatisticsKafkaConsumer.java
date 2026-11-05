package com.ems.teachmate.questionbank.infrastructure.messaging.kafka;

import com.ems.teachmate.questionbank.application.command.ApplyQuestionContributionCommand;
import com.ems.teachmate.questionbank.application.port.in.QuestionStatisticsUseCase;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "teachmate.events.kafka.enabled", havingValue = "true")
class QuestionStatisticsKafkaConsumer {
  private static final String EVENT_TYPE = "attempt.question-result-finalized";

  private final ObjectMapper objectMapper;
  private final QuestionStatisticsUseCase statistics;

  @KafkaListener(
      topics = "${teachmate.events.kafka.topic}",
      groupId = "${teachmate.question.statistics.consumer-group:question-statistics-v1}")
  void consume(String message) {
    JsonNode envelope = objectMapper.readTree(message);
    if (!EVENT_TYPE.equals(envelope.path("eventType").asString())) return;
    JsonNode payload = envelope.path("payload");
    statistics.apply(
        new ApplyQuestionContributionCommand(
            uuid(payload, "attemptId"),
            uuid(payload, "questionId"),
            payload.path("eventVersion").asLong(),
            payload.path("eligible").asBoolean(),
            payload.path("isCorrect").asBoolean(),
            decimal(payload, "score"),
            decimal(payload, "maxScore"),
            Instant.parse(payload.path("finalizedAt").asString())));
    log.debug(
        "Applied question statistic contribution attemptId={} questionId={} version={}",
        payload.path("attemptId").asString(),
        payload.path("questionId").asString(),
        payload.path("eventVersion").asLong());
  }

  private static UUID uuid(JsonNode payload, String field) {
    return UUID.fromString(payload.path(field).asString());
  }

  private static BigDecimal decimal(JsonNode payload, String field) {
    JsonNode value = payload.path(field);
    return value.isMissingNode() || value.isNull() ? null : value.decimalValue();
  }
}
