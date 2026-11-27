package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.command.SaveSubjectCommand;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.query.SubjectView;
import com.ems.teachmate.curriculum.application.service.SubjectService;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.CurriculumChangeAction;
import com.ems.teachmate.curriculum.domain.model.CurriculumNodeType;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class SubjectServiceTests {
  private static final Instant NOW = Instant.parse("2026-10-17T07:00:00Z");
  private static final TenantContext TEACHER =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "subject-service-test");

  private final SubjectStore subjects = mock(SubjectStore.class);
  private final CurriculumChangeStore changes = mock(CurriculumChangeStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final SubjectService service =
      new SubjectService(subjects, changes, rbac, Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void allowTeacher() {
    when(rbac.hasEffectivePermission(eq(TEACHER.accountId()), eq(TEACHER.tenantId()), any()))
        .thenReturn(true);
    when(subjects.create(eq(TEACHER), any())).thenAnswer(call -> call.getArgument(1));
    when(subjects.save(eq(TEACHER), any())).thenAnswer(call -> call.getArgument(1));
  }

  @Test
  void restoresAndLogsInTheSameWriteOrder() {
    Subject archived = existingSubject().archive(NOW.minusSeconds(30));
    when(subjects.findForUpdate(TEACHER, archived.id())).thenReturn(Optional.of(archived));
    SubjectView restored = service.restore(TEACHER, archived.id());
    assertThat(restored.status()).isEqualTo("ACTIVE");
    assertThat(restored.updatedAt()).isEqualTo(NOW);
    assertThat(recordedChange(archived.id()).action()).isEqualTo(CurriculumChangeAction.RESTORED);
    InOrder writes = inOrder(subjects, changes);
    writes.verify(subjects).findForUpdate(TEACHER, archived.id());
    writes.verify(subjects).save(eq(TEACHER), any());
    writes.verify(changes).append(eq(TEACHER), any());
  }

  @Test
  void rejectsRestoringAnActiveSubjectWithoutWritingOrLogging() {
    Subject active = existingSubject();
    assertThatThrownBy(() -> service.restore(TEACHER, active.id()))
        .isInstanceOf(CurriculumConflictException.class);
    verify(subjects, never()).save(any(), any());
    verifyNoInteractions(changes);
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
    CurriculumChange change = recordedChange(created.id());
    assertThat(change.action()).isEqualTo(CurriculumChangeAction.CREATED);
    assertThat(change.nameBefore()).isNull();
    assertThat(change.nameAfter()).isEqualTo("Toán");
    InOrder writes = inOrder(subjects, changes);
    writes.verify(subjects).create(eq(TEACHER), any());
    writes.verify(changes).append(eq(TEACHER), any());
  }

  @ParameterizedTest
  @CsvSource({"Đại số,Lớp 10,", "Toán,Lớp 11,", "Toán,Lớp 10,GDPT 2018"})
  void logsChangesToEachSubjectField(String name, String gradeLevel, String framework) {
    Subject existing = existingSubject();
    SubjectView updated =
        service.update(new SaveSubjectCommand(TEACHER, existing.id(), name, gradeLevel, framework));

    assertThat(updated.name()).isEqualTo(name);
    assertThat(updated.updatedAt()).isEqualTo(NOW);
    CurriculumChange change = recordedChange(existing.id());
    assertThat(change.action()).isEqualTo(CurriculumChangeAction.SUBJECT_UPDATED);
    assertThat(change.nameBefore()).isEqualTo(existing.name());
    assertThat(change.nameAfter()).isEqualTo(name);
    InOrder writes = inOrder(subjects, changes);
    writes.verify(subjects).findForUpdate(TEACHER, existing.id());
    writes.verify(subjects).save(eq(TEACHER), any());
    writes.verify(changes).append(eq(TEACHER), any());
  }

  @Test
  void archivesAndLogsOnlyTheFirstStateTransition() {
    Subject existing = existingSubject();
    SubjectView archived = service.archive(TEACHER, existing.id());
    assertThat(archived.status()).isEqualTo("ARCHIVED");
    when(subjects.findForUpdate(TEACHER, existing.id()))
        .thenReturn(Optional.of(existing.archive(NOW)));
    service.archive(TEACHER, existing.id());
    assertThat(recordedChange(existing.id()).action()).isEqualTo(CurriculumChangeAction.ARCHIVED);
  }

  @ParameterizedTest
  @CsvSource({"Toán,Lớp 10,", "' Toán ',' Lớp 10 ','   '", "' Toán ',Lớp 10,' GDPT 2018 '"})
  void doesNotLogUpdatesThatOnlyChangeWhitespace(String name, String grade, String framework) {
    Subject existing = existingSubject();
    if (framework != null && !framework.isBlank())
      when(subjects.findForUpdate(TEACHER, existing.id()))
          .thenReturn(Optional.of(existing.update("Toán", "Lớp 10", "GDPT 2018", NOW)));
    service.update(new SaveSubjectCommand(TEACHER, existing.id(), name, grade, framework));
    verifyNoInteractions(changes);
  }

  @Test
  void rejectsUpdatingArchivedSubject() {
    Subject archived = existingSubject().archive(NOW);
    when(subjects.findForUpdate(TEACHER, archived.id())).thenReturn(Optional.of(archived));

    assertThatThrownBy(
            () ->
                service.update(
                    new SaveSubjectCommand(TEACHER, archived.id(), "Toán", "Lớp 11", null)))
        .isInstanceOf(CurriculumConflictException.class);
    verify(subjects, never()).save(any(), any());
    verifyNoInteractions(changes);
  }

  @Test
  void hidesSubjectsOutsideTheWorkspaceAsNotFound() {
    UUID foreignSubject = UUID.randomUUID();
    when(subjects.findById(TEACHER, foreignSubject)).thenReturn(Optional.empty());
    when(subjects.findForUpdate(TEACHER, foreignSubject)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.get(TEACHER, foreignSubject))
        .isInstanceOf(CurriculumNotFoundException.class);
    assertThatThrownBy(() -> service.archive(TEACHER, foreignSubject))
        .isInstanceOf(CurriculumNotFoundException.class);
    assertThatThrownBy(() -> service.restore(TEACHER, foreignSubject))
        .isInstanceOf(CurriculumNotFoundException.class);
    assertThatThrownBy(
            () ->
                service.update(new SaveSubjectCommand(TEACHER, foreignSubject, "Toán", "10", null)))
        .isInstanceOf(CurriculumNotFoundException.class);
    verifyNoInteractions(changes);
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
    verifyNoInteractions(changes);
  }

  @ParameterizedTest
  @ValueSource(strings = {"create", "update", "archive", "restore"})
  void rejectsWritesBeforeLookupOrLoggingWhenPermissionIsRevoked(String operation) {
    when(rbac.hasEffectivePermission(TEACHER.accountId(), TEACHER.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(false);
    assertThatThrownBy(() -> write(operation, UUID.randomUUID()))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    verifyNoInteractions(subjects, changes);
  }

  @ParameterizedTest
  @ValueSource(strings = {"create", "update", "archive", "restore"})
  void doesNotLogWhenTheSubjectWriteFails(String operation) {
    Subject existing = existingSubject();
    if (operation.equals("restore"))
      when(subjects.findForUpdate(TEACHER, existing.id()))
          .thenReturn(Optional.of(existing.archive(NOW)));
    InvalidCurriculumDataException failure =
        new InvalidCurriculumDataException(CurriculumErrorCode.NAME_DUPLICATE, "/name");
    if (operation.equals("create")) when(subjects.create(eq(TEACHER), any())).thenThrow(failure);
    else when(subjects.save(eq(TEACHER), any())).thenThrow(failure);
    assertThatThrownBy(() -> write(operation, existing.id())).isSameAs(failure);
    verifyNoInteractions(changes);
  }

  private void write(String operation, UUID id) {
    SaveSubjectCommand command = new SaveSubjectCommand(TEACHER, id, "Đại số", "Lớp 11", null);
    switch (operation) {
      case "create" -> service.create(command);
      case "update" -> service.update(command);
      case "restore" -> service.restore(TEACHER, id);
      case "archive" -> service.archive(TEACHER, id);
      default -> throw new AssertionError(operation);
    }
  }

  private CurriculumChange recordedChange(UUID subjectId) {
    ArgumentCaptor<List<CurriculumChange>> batch = ArgumentCaptor.captor();
    verify(changes).append(eq(TEACHER), batch.capture());
    assertThat(batch.getValue()).hasSize(1);
    CurriculumChange change = batch.getValue().getFirst();
    assertThat(change.workspaceId()).isEqualTo(TEACHER.tenantId());
    assertThat(change.subjectId()).isEqualTo(subjectId);
    assertThat(change.nodeId()).isEqualTo(subjectId);
    assertThat(change.nodeType()).isEqualTo(CurriculumNodeType.SUBJECT);
    assertThat(change.actorId()).isEqualTo(TEACHER.accountId());
    assertThat(change.occurredAt()).isEqualTo(NOW);
    return change;
  }

  private Subject existingSubject() {
    Subject subject =
        Subject.create(
            TEACHER.tenantId(), "Toán", "Lớp 10", null, TEACHER.accountId(), NOW.minusSeconds(60));
    when(subjects.findForUpdate(TEACHER, subject.id())).thenReturn(Optional.of(subject));
    return subject;
  }
}
