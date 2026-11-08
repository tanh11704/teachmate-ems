package com.ems.teachmate.questionbank.infrastructure.messaging.kafka;

import com.ems.teachmate.questionbank.application.service.QuestionImportJobs;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "teachmate.events.kafka.enabled", havingValue = "true")
@ConditionalOnExpression("'${teachmate.question.import.dispatch:}' != 'local'")
public class QuestionImportKafkaConsumer {
  private final ObjectMapper json;
  private final QuestionImportJobs jobs;

  @KafkaListener(
      topics = "${teachmate.events.kafka.topic}",
      groupId = "question-import-v1",
      concurrency = "${teachmate.question.import.max-concurrent:2}")
  public void consume(String message) {
    JsonNode event = json.readTree(message);
    if (!"question-import.requested".equals(event.path("eventType").asString())) return;
    jobs.process(UUID.fromString(event.path("payload").path("importId").asString()));
  }
}
