package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.service.ClassroomRosterService;
import com.ems.teachmate.classroom.domain.exception.ClassroomAccessDeniedException;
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
    when(directory.emailsByIds(tenant, ids))
        .thenReturn(
            Map.of(ids.get(0), "student-a@example.test", ids.get(1), "student-b@example.test"));
    assertThat(service.roster(tenant, classroomId, 0, 2).items())
        .extracting(item -> item.studentEmail())
        .containsExactly("student-a@example.test", "student-b@example.test");
    verify(directory).emailsByIds(tenant, ids);
    verifyNoMoreInteractions(directory);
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

  private Enrollment enrollment() {
    return new Enrollment(
        UUID.randomUUID(),
        classroomId,
        UUID.randomUUID(),
        com.ems.teachmate.classroom.domain.model.EnrollmentStatus.ACTIVE,
        Instant.parse("2026-10-18T00:00:00Z"));
  }
}
