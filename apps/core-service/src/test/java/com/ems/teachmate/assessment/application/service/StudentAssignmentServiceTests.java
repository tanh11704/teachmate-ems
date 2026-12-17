package com.ems.teachmate.assessment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.out.LearnerAccess;
import com.ems.teachmate.assessment.application.port.out.StudentAssignmentCatalog;
import com.ems.teachmate.assessment.application.port.out.StudentAssignmentCatalog.Bucket;
import com.ems.teachmate.assessment.application.port.out.StudentAssignmentCatalog.Row;
import com.ems.teachmate.assessment.application.port.out.StudentAssignmentCatalog.Slice;
import com.ems.teachmate.assessment.application.port.out.StudentAttempts;
import com.ems.teachmate.assessment.application.port.out.StudentAttempts.Summary;
import com.ems.teachmate.assessment.application.port.out.StudentClassrooms;
import com.ems.teachmate.assessment.application.port.out.StudentClassrooms.CurrentClassroom;
import com.ems.teachmate.assessment.application.query.StudentAssignmentPage;
import com.ems.teachmate.assessment.application.query.StudentAssignmentView;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.assessment.domain.model.StudentAssignmentState;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StudentAssignmentServiceTests {
  private static final Instant NOW = Instant.parse("2026-12-04T08:00:00Z");

  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "tm60");
  private final CurrentClassroom classroom =
      new CurrentClassroom(UUID.randomUUID(), UUID.randomUUID(), "Lớp 7", "Toán");
  private final LearnerAccess access = mock(LearnerAccess.class);
  private final StudentClassrooms classrooms = mock(StudentClassrooms.class);
  private final StudentAssignmentCatalog catalog = mock(StudentAssignmentCatalog.class);
  private final StudentAttempts attempts = mock(StudentAttempts.class);
  private final StudentAssignmentService service =
      new StudentAssignmentService(
          access, classrooms, catalog, attempts, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void deniesBothOperationsBeforeLookingUpData() {
    assertDenied(
        () -> service.list(tenant, Bucket.OPEN, 0, 20),
        AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED);
    assertDenied(
        () -> service.get(tenant, UUID.randomUUID()),
        AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED);
    verifyNoInteractions(classrooms, catalog, attempts);
  }

  @Test
  void validatesListArgumentsForInternalCallers() {
    when(access.isActiveStudent(tenant)).thenReturn(true);
    assertDenied(
        () -> service.list(tenant, Bucket.OPEN, -1, 20),
        AssessmentPolicyError.STUDENT_ASSIGNMENT_FILTER_INVALID);
    assertDenied(
        () -> service.list(tenant, Bucket.OPEN, 0, 101),
        AssessmentPolicyError.STUDENT_ASSIGNMENT_FILTER_INVALID);
    verifyNoInteractions(classrooms, catalog, attempts);
  }

  @Test
  void returnsEmptyPageAndConcealsDetailWithoutCurrentEnrollment() {
    allowedIn();
    assertThat(service.list(tenant, Bucket.DONE, 2, 10))
        .isEqualTo(new StudentAssignmentPage(List.of(), 2, 10, 0, 0, false));
    assertDenied(
        () -> service.get(tenant, UUID.randomUUID()), AssessmentPolicyError.ASSIGNMENT_NOT_FOUND);
    verifyNoInteractions(catalog, attempts);
  }

  @Test
  void dropsUnexpectedClassroomsAndUsesTheAccountForEveryLookup() {
    allowedIn(classroom);
    Row visible = row(classroom.classroomId());
    Row mismatched = row(UUID.randomUUID());
    when(catalog.page(
            tenant.accountId(), List.of(classroom.key()), List.of(), Bucket.OPEN, NOW, 0, 1))
        .thenReturn(new Slice(List.of(visible, mismatched), 2));
    when(attempts.summaries(tenant.accountId(), List.of(visible.assignmentId()), NOW))
        .thenReturn(Map.of(visible.assignmentId(), new Summary(1, false)));

    StudentAssignmentPage page = service.list(tenant, Bucket.OPEN, 0, 1);
    verify(classrooms).current(tenant.accountId());
    verify(attempts).summaries(tenant.accountId(), List.of(visible.assignmentId()), NOW);
    assertThat(page.totalItems()).isEqualTo(2);
    assertThat(page.totalPages()).isEqualTo(2);
    assertThat(page.hasNext()).isTrue();
    assertThat(page.items())
        .singleElement()
        .satisfies(
            item -> {
              assertThat(item.assignmentId()).isEqualTo(visible.assignmentId());
              assertThat(item.classroomName()).isEqualTo(classroom.name());
              assertThat(item.status()).isEqualTo(StudentAssignmentState.OPEN);
              assertThat(item.startable()).isTrue();
              assertThat(item.resumable()).isFalse();
              assertThat(item.attemptsUsed()).isEqualTo(1);
              assertThat(item.attemptsRemaining()).isEqualTo(1);
            });
  }

  @Test
  void detailUsesCurrentClassroomsAndExhaustionPreventsStarting() {
    allowedIn(classroom);
    Row mismatched = row(UUID.randomUUID());
    when(catalog.find(tenant.accountId(), mismatched.assignmentId(), List.of(classroom.key())))
        .thenReturn(Optional.of(mismatched));
    assertDenied(
        () -> service.get(tenant, mismatched.assignmentId()),
        AssessmentPolicyError.ASSIGNMENT_NOT_FOUND);
    verifyNoInteractions(attempts);

    Row visible = row(classroom.classroomId());
    when(catalog.find(tenant.accountId(), visible.assignmentId(), List.of(classroom.key())))
        .thenReturn(Optional.of(visible));
    when(attempts.summaries(tenant.accountId(), List.of(visible.assignmentId()), NOW))
        .thenReturn(Map.of(visible.assignmentId(), new Summary(2, false)));

    StudentAssignmentView detail = service.get(tenant, visible.assignmentId());
    assertThat(detail.status()).isEqualTo(StudentAssignmentState.COMPLETED);
    assertThat(detail.attemptsRemaining()).isZero();
    assertThat(detail.startable()).isFalse();
    assertThat(detail.resumable()).isFalse();
  }

  private void allowedIn(CurrentClassroom... current) {
    when(access.isActiveStudent(tenant)).thenReturn(true);
    when(classrooms.current(tenant.accountId())).thenReturn(List.of(current));
  }

  private Row row(UUID classroomId) {
    return new Row(
        UUID.randomUUID(),
        classroomId,
        "Phân số",
        AssessmentType.QUIZ,
        NOW.minusSeconds(60),
        NOW.plusSeconds(60),
        3600,
        2);
  }

  private static void assertDenied(Runnable operation, AssessmentPolicyError expected) {
    assertThatThrownBy(operation::run)
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> assertThat(exception.error()).isEqualTo(expected));
  }
}
