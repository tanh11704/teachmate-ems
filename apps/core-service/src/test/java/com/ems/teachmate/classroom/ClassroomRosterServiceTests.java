package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.service.ClassroomRosterService;
import com.ems.teachmate.classroom.domain.exception.ClassroomAccessDeniedException;
import com.ems.teachmate.classroom.domain.model.ClassroomAccessLevel;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentPage;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ClassroomRosterServiceTests {
  private final EnrollmentStore enrollments = mock(EnrollmentStore.class);
  private final ClassroomAccess classrooms = mock(ClassroomAccess.class);
  private final AccountDirectoryUseCase directory = mock(AccountDirectoryUseCase.class);
  private final ClassroomRosterService service =
      new ClassroomRosterService(enrollments, classrooms, directory);
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test-roster");
  private final UUID classroomId = UUID.randomUUID();

  @Test
  void resolvesAllStudentsInThePageWithOneDirectoryCall() {
    List<Enrollment> items = List.of(enrollment(), enrollment());
    List<UUID> ids = items.stream().map(Enrollment::studentId).toList();
    when(enrollments.roster(tenant.tenantId(), classroomId, 0, 2))
        .thenReturn(new EnrollmentPage(items, 0, 2, 3, 2, true));
    when(directory.studentsByIds(tenant, ids))
        .thenReturn(
            Map.of(
                ids.get(0),
                new AccountDirectoryUseCase.StudentIdentity(
                    "Nguyễn An", "ng***@example.test", null),
                ids.get(1),
                new AccountDirectoryUseCase.StudentIdentity(
                    "Trần Bình", "tr***@example.test", null)));
    assertThat(service.roster(tenant, classroomId, 0, 2).items())
        .extracting(item -> item.studentDisplayName())
        .containsExactly("Nguyễn An", "Trần Bình");
    verify(directory).studentsByIds(tenant, ids);
    verifyNoMoreInteractions(directory);
  }

  @Test
  void batchesPeriodsOnceAndMapsThemToTheMatchingEnrollment() {
    List<Enrollment> items = List.of(enrollment(), enrollment());
    List<UUID> ids = items.stream().map(Enrollment::id).toList();
    Instant start = Instant.parse("2026-10-18T00:00:00Z");
    when(enrollments.roster(tenant.tenantId(), classroomId, 0, 2))
        .thenReturn(new EnrollmentPage(items, 0, 2, 2, 1, false));
    when(enrollments.periods(tenant.tenantId(), ids))
        .thenReturn(
            Map.of(
                ids.get(1),
                List.of(
                    new com.ems.teachmate.classroom.domain.model.EnrollmentPeriod(
                        start, null, null))));
    when(directory.studentsByIds(eq(tenant), anyList())).thenReturn(Map.of());
    com.ems.teachmate.classroom.application.query.EnrollmentPageView result =
        service.roster(tenant, classroomId, 0, 2);
    assertThat(result.items().get(0).periods()).isEmpty();
    assertThat(result.items().get(1).periods())
        .containsExactly(
            new com.ems.teachmate.classroom.application.query.EnrollmentPeriodView(
                start, null, null));
    verify(enrollments, times(1)).periods(tenant.tenantId(), ids);
  }

  @Test
  void rejectsUnauthorizedReadBeforeLoadingEnrollmentsOrIdentities() {
    doThrow(new ClassroomAccessDeniedException())
        .when(classrooms)
        .requireReadable(tenant, classroomId);
    assertThatThrownBy(() -> service.roster(tenant, classroomId, 0, 20))
        .isInstanceOf(ClassroomAccessDeniedException.class);
    verifyNoInteractions(enrollments, directory);
  }

  @Test
  void assistantNeverReceivesFullEmailEvenWhenDirectoryAllowsWorkspaceEmailRead() {
    Enrollment item = enrollment();
    when(enrollments.roster(tenant.tenantId(), classroomId, 0, 20))
        .thenReturn(new EnrollmentPage(List.of(item), 0, 20, 1, 1, false));
    when(directory.studentsByIds(tenant, List.of(item.studentId())))
        .thenReturn(
            Map.of(
                item.studentId(),
                new AccountDirectoryUseCase.StudentIdentity(
                    "Tên", "st***@example.test", "student@example.test")));
    when(classrooms.requireReadable(tenant, classroomId))
        .thenReturn(ClassroomAccessLevel.ASSISTANT);
    assertThat(service.roster(tenant, classroomId, 0, 20).items().get(0).studentEmail()).isNull();
    assertThat(service.roster(tenant, classroomId, 0, 20).items().get(0).studentMaskedEmail())
        .isEqualTo("st***@example.test");
    verify(classrooms, times(2)).requireReadable(tenant, classroomId);
    when(classrooms.requireReadable(tenant, classroomId))
        .thenReturn(ClassroomAccessLevel.CO_TEACHER);
    assertThat(service.roster(tenant, classroomId, 0, 20).items().get(0).studentEmail())
        .isEqualTo("student@example.test");
  }

  private Enrollment enrollment() {
    return new Enrollment(
        UUID.randomUUID(),
        classroomId,
        UUID.randomUUID(),
        com.ems.teachmate.classroom.domain.model.EnrollmentStatus.ACTIVE,
        Instant.parse("2026-10-18T00:00:00Z"),
        null);
  }
}
