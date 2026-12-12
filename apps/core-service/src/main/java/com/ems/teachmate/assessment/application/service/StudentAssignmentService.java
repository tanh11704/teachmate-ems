package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.StudentAssignments;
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
import com.ems.teachmate.assessment.domain.model.StudentAssignmentState;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class StudentAssignmentService implements StudentAssignments {
  private final LearnerAccess access;
  private final StudentClassrooms classrooms;
  private final StudentAssignmentCatalog catalog;
  private final StudentAttempts attempts;
  private final Clock clock;

  @Override
  public StudentAssignmentPage list(TenantContext tenant, Bucket bucket, int page, int size) {
    requireAccess(tenant);
    if (bucket == null)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.STUDENT_ASSIGNMENT_FILTER_INVALID, "status");
    if (page < 0)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.STUDENT_ASSIGNMENT_FILTER_INVALID, "page");
    if (size < 1 || size > 100)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.STUDENT_ASSIGNMENT_FILTER_INVALID, "size");
    UUID studentId = tenant.accountId();
    Instant now = clock.instant();
    Map<UUID, CurrentClassroom> current = currentClassrooms(studentId);
    if (current.isEmpty()) return new StudentAssignmentPage(List.of(), page, size, 0, 0, false);

    List<UUID> resumableAfterClose =
        bucket == Bucket.UPCOMING
            ? List.of()
            : attempts.resumableAfterClose(
                studentId,
                current.values().stream()
                    .map(classroom -> classroom.key().workspaceId())
                    .distinct()
                    .toList(),
                now);
    Slice slice =
        catalog.page(
            studentId,
            current.values().stream().map(CurrentClassroom::key).toList(),
            resumableAfterClose,
            bucket,
            now,
            page,
            size);
    List<Row> rows =
        slice.rows().stream().filter(row -> current.containsKey(row.classroomId())).toList();
    Map<UUID, Summary> summaries =
        rows.isEmpty()
            ? Map.of()
            : attempts.summaries(studentId, rows.stream().map(Row::assignmentId).toList(), now);
    List<StudentAssignmentView> items =
        rows.stream()
            .map(row -> view(row, current.get(row.classroomId()), summaries, now))
            .toList();
    int totalPages = Math.toIntExact(Math.ceilDiv(slice.total(), size));
    return new StudentAssignmentPage(
        items, page, size, slice.total(), totalPages, page < totalPages - 1);
  }

  @Override
  public StudentAssignmentView get(TenantContext tenant, UUID assignmentId) {
    requireAccess(tenant);
    UUID studentId = tenant.accountId();
    Instant now = clock.instant();
    Map<UUID, CurrentClassroom> current = currentClassrooms(studentId);
    if (current.isEmpty()) throw notFound();
    Row row =
        catalog
            .find(
                studentId,
                assignmentId,
                current.values().stream().map(CurrentClassroom::key).toList())
            .filter(candidate -> current.containsKey(candidate.classroomId()))
            .orElseThrow(StudentAssignmentService::notFound);
    return view(
        row,
        current.get(row.classroomId()),
        attempts.summaries(studentId, List.of(assignmentId), now),
        now);
  }

  private Map<UUID, CurrentClassroom> currentClassrooms(UUID studentId) {
    // The catalog enforces exact workspace/classroom pairs in SQL. Globally unique classroom IDs
    // are sufficient for resolving display metadata from those rows.
    return classrooms.current(studentId).stream()
        .collect(Collectors.toMap(CurrentClassroom::classroomId, Function.identity()));
  }

  private void requireAccess(TenantContext tenant) {
    if (!access.isActiveStudent(tenant))
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
  }

  private static AssessmentPolicyException notFound() {
    return new AssessmentPolicyException(AssessmentPolicyError.ASSIGNMENT_NOT_FOUND, null);
  }

  private static StudentAssignmentView view(
      Row row, CurrentClassroom classroom, Map<UUID, Summary> summaries, Instant now) {
    Summary summary = summaries.getOrDefault(row.assignmentId(), new Summary(0, false));
    int attemptsUsed = summary.used();
    StudentAssignmentState status =
        StudentAssignmentState.of(
            row.opensAt(),
            row.closesAt(),
            row.maxAttempts(),
            attemptsUsed,
            summary.resumable(),
            now);
    return new StudentAssignmentView(
        row.assignmentId(),
        row.classroomId(),
        classroom.name(),
        classroom.subject(),
        row.title(),
        row.type(),
        row.opensAt(),
        row.closesAt(),
        row.durationSeconds(),
        row.maxAttempts(),
        attemptsUsed,
        StudentAssignmentState.remaining(row.maxAttempts(), attemptsUsed),
        status,
        status.startable(),
        status.startable() && summary.resumable());
  }
}
