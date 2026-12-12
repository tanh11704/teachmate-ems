package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.out.ClassroomRecipients;
import com.ems.teachmate.assessment.application.service.*;
import com.ems.teachmate.assessment.domain.exception.AssignmentRecipientsException;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.classroom.application.query.CurrentEnrollment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class AssessmentAssignmentReadTests {
  @Test
  void lateJoinerDisappearsAfterReceivingAnotherAssignmentOfSameAssessment() {
    UUID workspace = UUID.randomUUID(),
        assessment = UUID.randomUUID(),
        classroom = UUID.randomUUID(),
        actor = UUID.randomUUID();
    AssessmentAssignment.Recipient original =
        new AssessmentAssignment.Recipient(UUID.randomUUID(), UUID.randomUUID());
    AssessmentAssignment.Recipient late =
        new AssessmentAssignment.Recipient(UUID.randomUUID(), UUID.randomUUID());
    AssessmentAssignment.Recipient restored =
        new AssessmentAssignment.Recipient(UUID.randomUUID(), UUID.randomUUID());
    Instant now = Instant.parse("2026-11-26T01:00:00Z");
    AssessmentAssignment classAssignment =
        new AssessmentAssignment(
            UUID.randomUUID(),
            workspace,
            assessment,
            UUID.randomUUID(),
            classroom,
            AssignmentKind.STANDARD,
            AssignmentTargetType.CLASSROOM,
            null,
            now,
            now.plusSeconds(60),
            List.of(original),
            List.of(),
            null,
            null,
            actor,
            now);
    Set<UUID> received = new HashSet<>(Set.of(original.studentId()));
    AssignmentEligibilityTests.StubStore store =
        new AssignmentEligibilityTests.StubStore() {
          @Override
          public Optional<AssessmentAssignment> find(TenantContext tenant, UUID id) {
            assertThat(tenant.tenantId()).isEqualTo(workspace);
            return Optional.of(classAssignment);
          }

          @Override
          public Set<UUID> existingRecipients(TenantContext tenant, UUID id, Collection<UUID> ids) {
            assertThat(id).isEqualTo(assessment);
            Set<UUID> result = new HashSet<>(received);
            result.retainAll(ids);
            return result;
          }
        };
    TenantContext tenant = new TenantContext(workspace, actor, "late-joiner-regression");
    ClassroomRecipients classes = mock(ClassroomRecipients.class);
    when(classes.currentEnrollments(tenant, classroom))
        .thenReturn(
            List.of(original, late, restored).stream()
                .map(r -> new CurrentEnrollment(r.enrollmentId(), r.studentId()))
                .toList());
    AssessmentAssignmentService service =
        new AssessmentAssignmentService(
            null,
            null,
            null,
            store,
            classes,
            null,
            null,
            new AssessmentAuthorization((t, p) -> true),
            null,
            Clock.fixed(now, ZoneOffset.UTC));
    assertThat(service.get(tenant, assessment, classAssignment.id()).lateJoinerEnrollmentIds())
        .containsExactly(late.enrollmentId(), restored.enrollmentId());
    received.add(late.studentId());
    assertThat(service.get(tenant, assessment, classAssignment.id()).lateJoinerEnrollmentIds())
        .containsExactly(restored.enrollmentId());
    assertThat(classAssignment.recipients()).containsExactly(original);
    verify(classes, times(2)).requireReadable(tenant, classroom);
  }

  @Test
  void duplicateMetadataUsesExplicitIdsAndOnlyRequestIndexesForSelectedTargets() {
    AssessmentAssignment.Recipient first =
        new AssessmentAssignment.Recipient(UUID.randomUUID(), UUID.randomUUID());
    AssessmentAssignment.Recipient second =
        new AssessmentAssignment.Recipient(UUID.randomUUID(), UUID.randomUUID());
    for (AssignmentTargetType target : AssignmentTargetType.values()) {
      AssignmentRecipientsException error =
          AssignmentRecipientsException.duplicate(
              target, List.of(first, second), Set.of(second.studentId()));
      assertThat(error.code()).isEqualTo("ASSIGNMENT_DUPLICATE_RECIPIENT");
      assertThat(error.duplicateEnrollmentIds()).containsExactly(second.enrollmentId());
      assertThat(error.fields())
          .containsExactly(
              target == AssignmentTargetType.CLASSROOM ? "classroomId" : "enrollmentIds/1");
    }
  }
}
