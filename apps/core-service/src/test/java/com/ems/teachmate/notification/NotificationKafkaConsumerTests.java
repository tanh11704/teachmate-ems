package com.ems.teachmate.notification;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.notification.infrastructure.messaging.AssignmentNotificationKafkaConsumer;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class NotificationKafkaConsumerTests {
  @Test
  void passesOnlyValidatedIdentityFieldsToTransactionalConsumer() {
    List<List<Object>> calls = new ArrayList<>();
    AssignmentNotificationKafkaConsumer listener =
        new AssignmentNotificationKafkaConsumer(
            new ObjectMapper(),
            (event, workspace, assessment, assignment, actor, correlation) ->
                calls.add(List.of(event, workspace, assessment, assignment, actor, correlation)));
    UUID event = UUID.randomUUID(),
        workspace = UUID.randomUUID(),
        assessment = UUID.randomUUID(),
        assignment = UUID.randomUUID(),
        actor = UUID.randomUUID();
    String json =
        """
        {"eventId":"%s","eventType":"assessment.assigned","schemaVersion":1,
         "tenantId":"%s","aggregateId":"%s","correlationId":"test","producer":"core-service",
         "payload":{"assessmentId":"%s","assignmentId":"%s","assignedBy":"%s","untrustedText":"DO NOT COPY"}}
        """
            .formatted(event, workspace, assessment, assessment, assignment, actor);
    listener.consume(json);
    assertThat(calls)
        .containsExactly(List.of(event, workspace, assessment, assignment, actor, "test"));
    assertThatThrownBy(
            () -> listener.consume(json.replace("\"schemaVersion\":1", "\"schemaVersion\":2")))
        .isInstanceOf(
            com.ems.teachmate.notification.infrastructure.messaging
                .NotificationEventRejectedException.class);
    assertThatThrownBy(
            () ->
                listener.consume(
                    json.replace(
                        "\"aggregateId\":\"" + assessment,
                        "\"aggregateId\":\"" + UUID.randomUUID())))
        .isInstanceOf(
            com.ems.teachmate.notification.infrastructure.messaging
                .NotificationEventRejectedException.class);
    listener.consume("{\"eventType\":\"report.generated\"}");
    assertThat(calls).hasSize(1);
  }
}
