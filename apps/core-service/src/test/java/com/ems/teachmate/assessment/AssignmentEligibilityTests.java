package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource.AssignmentEvidenceContext;
import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.application.service.AssignmentEligibilityService;
import com.ems.teachmate.assessment.domain.model.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class AssignmentEligibilityTests {
  @Test
  void currentEnrollmentIsRequiredButWindowIsOnlyReported() {
    StubStore store = new StubStore();
    ClassroomRecipients classrooms = mock(ClassroomRecipients.class);
    AssignmentEligibility service = new AssignmentEligibilityService(store, classrooms);
    UUID student = UUID.randomUUID(), id = UUID.randomUUID(), classroom = UUID.randomUUID();
    Instant opens = Instant.parse("2099-01-01T00:00:00Z"), closes = opens.plusSeconds(60);

    assertThat(service.check(student, id, opens).reason())
        .isEqualTo(AssignmentEligibility.Reason.NOT_RECIPIENT);
    verifyNoInteractions(classrooms);
    AssessmentAssignment a =
        new AssessmentAssignment(
            id,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            classroom,
            AssignmentKind.STANDARD,
            AssignmentTargetType.STUDENTS,
            null,
            opens,
            closes,
            List.of(new AssessmentAssignment.Recipient(UUID.randomUUID(), student)),
            List.of(),
            null,
            null,
            UUID.randomUUID(),
            opens);
    store.assignment = a;
    assertThat(service.check(student, id, opens).reason())
        .isEqualTo(AssignmentEligibility.Reason.ENROLLMENT_INACTIVE);
    verify(classrooms).hasCurrentEnrollment(student, a.workspaceId(), classroom);
    when(classrooms.hasCurrentEnrollment(student, a.workspaceId(), classroom)).thenReturn(true);
    assertThat(service.check(student, id, opens.minusSeconds(1)).window())
        .isEqualTo(AssignmentEligibility.Window.UPCOMING);
    assertThat(service.check(student, id, opens).window())
        .isEqualTo(AssignmentEligibility.Window.OPEN);
    assertThat(service.check(student, id, closes).window())
        .isEqualTo(AssignmentEligibility.Window.CLOSED);
    assertThat(service.check(student, id, closes).eligible()).isTrue();
    when(classrooms.hasCurrentEnrollment(student, a.workspaceId(), classroom)).thenReturn(false);
    assertThat(service.check(student, id, opens).eligible()).isFalse();
    when(classrooms.hasCurrentEnrollment(student, a.workspaceId(), classroom)).thenReturn(true);
    assertThat(service.check(student, id, opens).publicationId()).isEqualTo(a.publicationId());
  }

  static class StubStore implements AssessmentAssignmentStore {
    @Override
    public Optional<AssignmentEvidenceContext> evidenceContext(UUID workspaceId, UUID id) {
      return Optional.empty();
    }

    AssessmentAssignment assignment;

    public Optional<AssessmentAssignment> findRecipient(UUID student, UUID id) {
      return Optional.ofNullable(assignment);
    }

    public void lockId(UUID id) {
      throw new AssertionError();
    }

    public Optional<AssessmentAssignment> find(
        com.ems.teachmate.tenancy.domain.TenantContext t, UUID id) {
      throw new AssertionError();
    }

    public boolean existsElsewhere(UUID id, UUID workspace) {
      throw new AssertionError();
    }

    public List<AssessmentAssignment> findForAssessment(
        com.ems.teachmate.tenancy.domain.TenantContext t, UUID id) {
      throw new AssertionError();
    }

    public Set<UUID> existingRecipients(
        com.ems.teachmate.tenancy.domain.TenantContext t, UUID id, Collection<UUID> students) {
      throw new AssertionError();
    }

    public void save(com.ems.teachmate.tenancy.domain.TenantContext t, AssessmentAssignment a) {
      throw new AssertionError();
    }
  }
}
