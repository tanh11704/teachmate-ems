package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.classroom.application.port.in.ClassroomUseCase;
import com.ems.teachmate.classroom.application.port.in.EnrollmentActivityQuery;
import com.ems.teachmate.classroom.application.query.EnrollmentStint;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EnrollmentActivityQueryTests {
  private static final Instant FROM = Instant.parse("2040-11-01T00:00:00Z");
  private static final Instant TO = Instant.parse("2040-12-01T00:00:00Z");
  private static final Instant BEFORE = FROM.minusSeconds(172800);

  @Autowired JdbcTemplate jdbc;
  @Autowired ClassroomUseCase classrooms;
  @Autowired EnrollmentActivityQuery activity;

  @Test
  void readsOverlappingPeriodsWithinWorkspaceAndFindsDistinctWorkspaces() {
    TenantContext owner = teacherWorkspace();
    TenantContext outsider = teacherWorkspace();
    TenantContext third = teacherWorkspace();
    period(third, enrollment(third, classroom(third), account()), BEFORE.minusSeconds(1), BEFORE);
    UUID classId = classroom(owner);
    UUID otherClassId = classroom(outsider);
    UUID student = account();
    UUID ignored = account();
    UUID otherStudent = account();
    UUID enrollment = enrollment(owner, classId, student);
    period(owner, enrollment, BEFORE.minusSeconds(1), BEFORE);
    period(owner, enrollment, BEFORE, null);
    period(owner, enrollment(owner, classId, ignored), BEFORE, FROM);
    period(owner, enrollment(owner, classId, account()), TO, null);
    period(outsider, enrollment(outsider, otherClassId, otherStudent), BEFORE, null);
    period(owner, enrollment(owner, classId, account()), FROM, FROM.plusSeconds(86400));

    classrooms.archive(owner, classId);
    Instant archivedAt = archiveTime(classId);
    assertThat(activity.stintsBetween(owner.tenantId(), FROM, TO))
        .hasSize(2)
        .contains(new EnrollmentStint(student, BEFORE, null, archivedAt))
        .noneMatch(
            stint -> stint.studentId().equals(otherStudent) || stint.studentId().equals(ignored));
    assertThat(activity.stintsBetween(outsider.tenantId(), FROM, TO))
        .containsExactly(new EnrollmentStint(otherStudent, BEFORE, null, null));
    assertThat(activity.workspacesWithEnrollmentBetween(FROM, TO))
        .contains(owner.tenantId(), outsider.tenantId())
        .doesNotContain(third.tenantId());
  }

  @Test
  void requiresArchiveTimestampAndPersistsItThroughService() {
    TenantContext owner = teacherWorkspace();
    UUID classId = classroom(owner);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE classroom.classrooms SET status = 'ARCHIVED' WHERE id = ?", classId))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ck_classrooms_archived_at");

    classrooms.archive(owner, classId);
    Instant archivedAt = archiveTime(classId);
    assertThat(archivedAt).isNotNull();
    classrooms.archive(owner, classId);
    assertThat(archiveTime(classId)).isEqualTo(archivedAt);
  }

  private Instant archiveTime(UUID classId) {
    return jdbc.queryForObject(
            "SELECT archived_at FROM classroom.classrooms WHERE id = ?",
            OffsetDateTime.class,
            classId)
        .toInstant();
  }

  private TenantContext teacherWorkspace() {
    UUID workspace = UUID.randomUUID();
    UUID teacher = account();
    jdbc.update(
        "INSERT INTO organization.workspaces(id, name, type) VALUES (?, 'Test', 'PERSONAL')",
        workspace);
    jdbc.update(
        """
        INSERT INTO identity.memberships(id, account_id, workspace_id, role, status)
        VALUES (?, ?, ?, 'TEACHER', 'ACTIVE')
        """,
        UUID.randomUUID(),
        teacher,
        workspace);
    return new TenantContext(workspace, teacher, "enrollment-activity-test");
  }

  private UUID account() {
    UUID id = UUID.randomUUID();
    jdbc.update("INSERT INTO identity.accounts(id, email) VALUES (?, ?)", id, id + "@example.test");
    return id;
  }

  private UUID classroom(TenantContext owner) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO classroom.classrooms(id, workspace_id, created_by, name, subject, join_code, status)
        VALUES (?, ?, ?, 'Test class', 'Math', ?, 'ACTIVE')
        """,
        id,
        owner.tenantId(),
        owner.accountId(),
        id.toString().substring(0, 8));
    return id;
  }

  private UUID enrollment(TenantContext owner, UUID classId, UUID student) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO classroom.enrollments(id, workspace_id, classroom_id, student_id, status)
        VALUES (?, ?, ?, ?, 'ACTIVE')
        """,
        id,
        owner.tenantId(),
        classId,
        student);
    return id;
  }

  private void period(TenantContext owner, UUID enrollment, Instant start, Instant end) {
    jdbc.update(
        """
        INSERT INTO classroom.enrollment_periods(id, workspace_id, enrollment_id, started_at, ended_at, end_status)
        VALUES (?, ?, ?, ?, ?, ?)
        """,
        UUID.randomUUID(),
        owner.tenantId(),
        enrollment,
        start.atOffset(ZoneOffset.UTC),
        end == null ? null : end.atOffset(ZoneOffset.UTC),
        end == null ? null : "WITHDRAWN");
  }
}
