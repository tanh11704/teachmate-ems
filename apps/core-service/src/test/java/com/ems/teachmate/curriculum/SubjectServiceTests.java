package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.command.SaveSubjectCommand;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.query.SubjectView;
import com.ems.teachmate.curriculum.application.service.SubjectService;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SubjectServiceTests {
  private static final Instant NOW = Instant.parse("2026-10-17T07:00:00Z");
  private static final TenantContext TEACHER =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "subject-service-test");

  private final SubjectStore subjects = mock(SubjectStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final SubjectService service =
      new SubjectService(subjects, rbac, Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void allowTeacher() {
    when(rbac.hasEffectivePermission(eq(TEACHER.accountId()), eq(TEACHER.tenantId()), any()))
        .thenReturn(true);
    when(subjects.create(eq(TEACHER), any())).thenAnswer(call -> call.getArgument(1));
    when(subjects.save(eq(TEACHER), any())).thenAnswer(call -> call.getArgument(1));
  }

  @Test
  void createsSubjectInCurrentWorkspaceStampedWithClockAndAuthor() {
    SubjectView created =
        service.create(new SaveSubjectCommand(TEACHER, null, " Toán ", "Lớp 10", "GDPT 2018"));

    assertThat(created.workspaceId()).isEqualTo(TEACHER.tenantId());
    assertThat(created.name()).isEqualTo("Toán");
    assertThat(created.status()).isEqualTo("ACTIVE");
    assertThat(created.createdAt()).isEqualTo(NOW);
    verify(rbac).hasEffectivePermission(TEACHER.accountId(), TEACHER.tenantId(), "CONTENT_AUTHOR");
  }

  @Test
  void updatesAndArchivesExistingSubject() {
    Subject existing = existingSubject();

    SubjectView updated =
        service.update(new SaveSubjectCommand(TEACHER, existing.id(), "Đại số", "Lớp 10", null));
    SubjectView archived = service.archive(TEACHER, existing.id());

    assertThat(updated.name()).isEqualTo("Đại số");
    assertThat(updated.updatedAt()).isEqualTo(NOW);
    assertThat(archived.status()).isEqualTo("ARCHIVED");
  }

  @Test
  void rejectsUpdatingArchivedSubject() {
    Subject archived = existingSubject().archive(NOW);
    when(subjects.findById(TEACHER, archived.id())).thenReturn(Optional.of(archived));

    assertThatThrownBy(
            () ->
                service.update(
                    new SaveSubjectCommand(TEACHER, archived.id(), "Toán", "Lớp 11", null)))
        .isInstanceOf(CurriculumConflictException.class);
    verify(subjects, never()).save(any(), any());
  }

  @Test
  void hidesSubjectsOutsideTheWorkspaceAsNotFound() {
    UUID foreignSubject = UUID.randomUUID();
    when(subjects.findById(TEACHER, foreignSubject)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.get(TEACHER, foreignSubject))
        .isInstanceOf(CurriculumNotFoundException.class);
    assertThatThrownBy(() -> service.archive(TEACHER, foreignSubject))
        .isInstanceOf(CurriculumNotFoundException.class);
  }

  @Test
  void requiresReadPermissionToListAndAuthorPermissionToChange() {
    TenantContext student = new TenantContext(TEACHER.tenantId(), UUID.randomUUID(), "student");
    when(rbac.hasEffectivePermission(student.accountId(), student.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
    Subject math = existingSubject();
    when(subjects.findAll(student, "toán", null, SubjectStatus.ACTIVE)).thenReturn(List.of(math));

    assertThat(service.list(student, "toán", null, SubjectStatus.ACTIVE)).hasSize(1);
    assertThatThrownBy(
            () -> service.create(new SaveSubjectCommand(student, null, "Toán", "Lớp 10", null)))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    verify(subjects, never()).create(eq(student), any());
  }

  private Subject existingSubject() {
    Subject subject =
        Subject.create(
            TEACHER.tenantId(), "Toán", "Lớp 10", null, TEACHER.accountId(), NOW.minusSeconds(60));
    when(subjects.findById(TEACHER, subject.id())).thenReturn(Optional.of(subject));
    return subject;
  }
}
