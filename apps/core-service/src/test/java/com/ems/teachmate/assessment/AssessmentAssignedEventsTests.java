package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.assessment.application.service.AssessmentAssignedEvents;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class AssessmentAssignedEventsTests {
  @Test
  void publishesOnlyApprovedMetadataAndSupplementaryScope() {
    List<DomainEventEnvelope> recorded = new ArrayList<>();
    AssessmentAssignedEvents events = new AssessmentAssignedEvents(recorded::add);
    UUID workspace = UUID.randomUUID(), actor = UUID.randomUUID(), assessment = UUID.randomUUID();
    Instant now = Instant.parse("2026-11-24T01:00:00Z");
    List<AssessmentAssignment.Recipient> recipients =
        List.of(new AssessmentAssignment.Recipient(UUID.randomUUID(), UUID.randomUUID()));
    for (AssignmentKind kind : AssignmentKind.values()) {
      AssessmentAssignment a =
          new AssessmentAssignment(
              UUID.randomUUID(),
              workspace,
              assessment,
              UUID.randomUUID(),
              UUID.randomUUID(),
              kind,
              AssignmentTargetType.STUDENTS,
              null,
              now,
              now.plusSeconds(3600),
              recipients,
              kind == AssignmentKind.SUPPLEMENTARY ? List.of(UUID.randomUUID()) : List.of(),
              kind == AssignmentKind.SUPPLEMENTARY ? actor : null,
              kind == AssignmentKind.SUPPLEMENTARY ? now : null,
              actor,
              now);
      events.publish(new TenantContext(workspace, actor, "assignment-event-test"), a);
      DomainEventEnvelope event = recorded.getLast();
      assertThat(event.eventType()).isEqualTo("assessment.assigned");
      assertThat(event.schemaVersion()).isEqualTo(1);
      assertThat(event.aggregateId()).isEqualTo(assessment);
      assertThat(event.tenantId()).isEqualTo(workspace);
      assertThat(event.payload())
          .containsEntry("recipientCount", 1)
          .containsEntry("publicationId", a.publicationId().toString());
      Set<String> expected =
          new HashSet<>(
              List.of(
                  "assignmentId",
                  "assessmentId",
                  "publicationId",
                  "classroomId",
                  "kind",
                  "targetType",
                  "recipientCount",
                  "opensAt",
                  "closesAt",
                  "assignedBy",
                  "assignedAt"));
      if (kind == AssignmentKind.SUPPLEMENTARY) expected.add("conceptIds");
      assertThat(event.payload().keySet()).isEqualTo(expected);
      assertThat(event.payload().toString())
          .doesNotContain(
              recipients.getFirst().studentId().toString(),
              recipients.getFirst().enrollmentId().toString());
    }
    assertThat(recorded).hasSize(2);
  }
}
