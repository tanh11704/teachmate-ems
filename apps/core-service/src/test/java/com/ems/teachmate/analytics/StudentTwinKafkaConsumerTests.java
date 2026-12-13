package com.ems.teachmate.analytics;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.ems.teachmate.analytics.application.port.in.StudentTwinIngestion;
import com.ems.teachmate.analytics.infrastructure.messaging.StudentTwinEventRejectedException;
import com.ems.teachmate.analytics.infrastructure.messaging.StudentTwinKafkaConsumer;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class StudentTwinKafkaConsumerTests {
  private final StudentTwinIngestion ingestion = mock(StudentTwinIngestion.class);
  private final StudentTwinKafkaConsumer consumer =
      new StudentTwinKafkaConsumer(new ObjectMapper(), ingestion);
  private final UUID eventId = UUID.randomUUID();
  private final UUID workspaceId = UUID.randomUUID();
  private final UUID attemptId = UUID.randomUUID();

  @Test
  void ignoresOtherEventTypes() {
    consumer.consume("{\"eventType\":\"attempt.submitted\"}");
    verifyNoInteractions(ingestion);
  }

  @Test
  void validatesEnvelopeAndKeepsPayloadScoresOutOfIngestion() {
    assertThatThrownBy(() -> consumer.consume(event(2, attemptId, "core-service")))
        .isInstanceOf(StudentTwinEventRejectedException.class);
    assertThatThrownBy(() -> consumer.consume(event(1, UUID.randomUUID(), "core-service")))
        .isInstanceOf(StudentTwinEventRejectedException.class);
    assertThatThrownBy(() -> consumer.consume(event(1, attemptId, "untrusted")))
        .isInstanceOf(StudentTwinEventRejectedException.class);
    verifyNoInteractions(ingestion);
    consumer.consume(event(1, attemptId, "core-service"));
    verify(ingestion).ingest(eventId, workspaceId, attemptId, 1, "twin-test");
  }

  @Test
  void skipsPermanentlyUnavailableSnapshotAndContinuesWithTheNextRecord() {
    doThrow(new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE))
        .doNothing()
        .when(ingestion)
        .ingest(eventId, workspaceId, attemptId, 1, "twin-test");

    consumer.consume(event(1, attemptId, "core-service"));
    consumer.consume(event(1, attemptId, "core-service"));

    verify(ingestion, times(2)).ingest(eventId, workspaceId, attemptId, 1, "twin-test");
  }

  @Test
  void propagatesInfrastructureFailuresForRetry() {
    RuntimeException unavailable = new IllegalStateException("source unavailable");
    doThrow(unavailable).when(ingestion).ingest(eventId, workspaceId, attemptId, 1, "twin-test");
    assertThatThrownBy(() -> consumer.consume(event(1, attemptId, "core-service")))
        .isSameAs(unavailable);
  }

  private String event(int schemaVersion, UUID payloadAttemptId, String producer) {
    return """
        {"eventType":"attempt.scored","eventId":"%s","tenantId":"%s","aggregateId":"%s",
        "schemaVersion":%d,"producer":"%s","correlationId":"twin-test",
        "payload":{"attemptId":"%s","scoreVersion":1,"score":"untrusted","itemResults":[]}}
        """
        .formatted(eventId, workspaceId, attemptId, schemaVersion, producer, payloadAttemptId);
  }
}
