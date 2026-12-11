package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.out.*;
import com.ems.teachmate.classroom.application.service.ClassroomCollaboratorService;
import com.ems.teachmate.classroom.domain.exception.*;
import com.ems.teachmate.classroom.domain.model.*;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase.StaffCandidate;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class ClassroomCollaboratorServiceTests {
  private final ClassroomCollaboratorStore rows = mock(ClassroomCollaboratorStore.class);
  private final ClassroomAccess access = mock(ClassroomAccess.class);
  private final ClassroomStore classes = mock(ClassroomStore.class);
  private final EnrollmentLifecycleStore lifecycle = mock(EnrollmentLifecycleStore.class);
  private final AccountDirectoryUseCase directory = mock(AccountDirectoryUseCase.class);
  private final Instant now = Instant.parse("2026-11-25T00:00:00Z");
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test-collaboration");
  private final UUID cls = UUID.randomUUID(), owner = UUID.randomUUID();
  private final ClassroomCollaboratorService service =
      new ClassroomCollaboratorService(
          rows, access, classes, lifecycle, directory, Clock.fixed(now, ZoneOffset.UTC));

  private ClassroomCollaborator pending() {
    return ClassroomCollaborator.invite(
        tenant.tenantId(), cls, tenant.accountId(), CollaboratorRole.ASSISTANT, owner, now);
  }

  private void locked() {
    when(lifecycle.lockClass(tenant, cls))
        .thenReturn(
            new JoinTarget(
                cls, tenant.tenantId(), "Lớp", "Toán", null, ClassroomStatus.ACTIVE, null, null));
  }

  @Test
  void acceptanceReReadsAfterLockAndCannotResurrectRevocation() {
    ClassroomCollaborator pending = pending();
    locked();
    when(directory.canCollaborate(tenant)).thenReturn(true);
    when(rows.findForAccount(tenant.tenantId(), pending.id(), tenant.accountId()))
        .thenReturn(Optional.of(pending), Optional.of(pending.revoke(owner, now)));
    assertThatThrownBy(() -> service.accept(tenant, pending.id()))
        .isInstanceOfSatisfying(
            ClassroomCollaboratorRejectedException.class,
            e -> assertThat(e.code()).isEqualTo("CLASSROOM_COLLABORATION_NOT_PENDING"));
    verify(rows, times(2)).findForAccount(tenant.tenantId(), pending.id(), tenant.accountId());
    org.mockito.InOrder locks = inOrder(lifecycle, directory, rows);
    locks.verify(lifecycle).lockClass(tenant, cls);
    locks.verify(directory).lockClassroomMemberships(tenant);
    locks.verify(rows).findForAccount(tenant.tenantId(), pending.id(), tenant.accountId());
    verify(rows, never()).save(any());
  }

  @Test
  void exactExpiryDoesNotSaveAndMissingEligibilityDeniesBeforeLookup() {
    ClassroomCollaborator expired =
        ClassroomCollaborator.invite(
            tenant.tenantId(),
            cls,
            tenant.accountId(),
            CollaboratorRole.CO_TEACHER,
            owner,
            now.minus(Duration.ofHours(168)));
    locked();
    when(directory.canCollaborate(tenant)).thenReturn(true);
    when(rows.findForAccount(tenant.tenantId(), expired.id(), tenant.accountId()))
        .thenReturn(Optional.of(expired));
    assertThatThrownBy(() -> service.accept(tenant, expired.id()))
        .isInstanceOfSatisfying(
            ClassroomCollaboratorRejectedException.class,
            e -> assertThat(e.code()).isEqualTo("CLASSROOM_COLLABORATION_EXPIRED"));
    verify(rows, never()).save(any());
    when(directory.canCollaborate(tenant)).thenReturn(false);
    assertThatThrownBy(() -> service.accept(tenant, UUID.randomUUID()))
        .isInstanceOf(TeacherWorkspaceAccessDeniedException.class);
  }

  @Test
  void selfAndOwnerAreInvalidTargets() {
    locked();
    when(classes.findById(tenant, cls))
        .thenReturn(
            Optional.of(
                new Classroom(
                    cls,
                    tenant.tenantId(),
                    owner,
                    "Lớp",
                    "Toán",
                    null,
                    null,
                    "ABCD1234",
                    ClassroomStatus.ACTIVE,
                    now,
                    now,
                    null)));
    for (UUID target : List.of(tenant.accountId(), owner)) {
      when(directory.teacherByEmail(tenant, "teacher@example.test"))
          .thenReturn(
              Optional.of(
                  new StaffCandidate(
                      target,
                      "Tên",
                      "te***@example.test",
                      true,
                      !target.equals(owner) && !target.equals(tenant.accountId()))));
      assertThatThrownBy(
              () ->
                  service.invite(tenant, cls, " Teacher@Example.Test ", CollaboratorRole.ASSISTANT))
          .isInstanceOfSatisfying(
              ClassroomCollaboratorRejectedException.class,
              e -> assertThat(e.code()).isEqualTo("CLASSROOM_COLLABORATOR_INVALID_TARGET"));
    }
    verify(rows, never()).create(any());
  }

  @Test
  void unknownAndIneligibleUseIdenticalSafeError() {
    locked();
    when(directory.teacherByEmail(tenant, "teacher@example.test")).thenReturn(Optional.empty());
    Throwable unknown =
        catchThrowable(
            () -> service.invite(tenant, cls, "teacher@example.test", CollaboratorRole.ASSISTANT));
    when(classes.findById(tenant, cls))
        .thenReturn(
            Optional.of(
                new Classroom(
                    cls,
                    tenant.tenantId(),
                    owner,
                    "Lớp",
                    "Toán",
                    null,
                    null,
                    "ABCD1234",
                    ClassroomStatus.ACTIVE,
                    now,
                    now,
                    null)));
    for (StaffCandidate candidate :
        List.of(
            new StaffCandidate(UUID.randomUUID(), null, null, false, false),
            new StaffCandidate(UUID.randomUUID(), null, null, false, true),
            new StaffCandidate(UUID.randomUUID(), null, null, true, true))) {
      when(directory.teacherByEmail(tenant, "teacher@example.test"))
          .thenReturn(Optional.of(candidate));
      Throwable ineligible =
          catchThrowable(
              () ->
                  service.invite(tenant, cls, "teacher@example.test", CollaboratorRole.ASSISTANT));
      assertThat(ineligible)
          .isInstanceOf(ClassroomCollaboratorRejectedException.class)
          .hasMessage(unknown.getMessage());
      assertThat(((ClassroomCollaboratorRejectedException) ineligible).code())
          .isEqualTo("CLASSROOM_COLLABORATOR_NOT_ELIGIBLE");
    }
  }

  @Test
  void inboxProjectsClassroomsAndUsesOnePageAndOneBatchedIdentityLookup() {
    when(directory.canReadClassrooms(tenant)).thenReturn(true);
    com.ems.teachmate.classroom.application.query.CollaborationInvitationEntry first =
        new com.ems.teachmate.classroom.application.query.CollaborationInvitationEntry(
            UUID.randomUUID(),
            cls,
            "Lớp một",
            "Toán",
            CollaboratorRole.CO_TEACHER,
            owner,
            now,
            now.plus(Duration.ofHours(168)));
    com.ems.teachmate.classroom.application.query.CollaborationInvitationEntry second =
        new com.ems.teachmate.classroom.application.query.CollaborationInvitationEntry(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Lớp hai",
            "Văn",
            CollaboratorRole.ASSISTANT,
            owner,
            now,
            now.plus(Duration.ofHours(168)));
    when(rows.inbox(tenant.tenantId(), tenant.accountId(), now, 1, 2))
        .thenReturn(new ClassroomCollaboratorStore.InboxPage(List.of(first, second), 5, 3, true));
    when(directory.staffByIds(tenant, List.of(owner)))
        .thenReturn(
            Map.of(
                owner, new AccountDirectoryUseCase.StaffIdentity("Chủ lớp", "ow***@example.test")));
    com.ems.teachmate.classroom.application.query.CollaborationInvitationPage result =
        service.inbox(tenant, 1, 2);
    assertThat(result.items())
        .extracting(
            com.ems.teachmate.classroom.application.query.CollaborationInvitation::classroomName)
        .containsExactly("Lớp một", "Lớp hai");
    assertThat(result.items())
        .extracting(
            com.ems.teachmate.classroom.application.query.CollaborationInvitation
                ::invitedByDisplayName)
        .containsOnly("Chủ lớp");
    assertThat(result.totalItems()).isEqualTo(5);
    assertThat(result.totalPages()).isEqualTo(3);
    assertThat(result.hasNext()).isTrue();
    verify(rows).inbox(tenant.tenantId(), tenant.accountId(), now, 1, 2);
    verifyNoMoreInteractions(rows);
    verify(directory).staffByIds(tenant, List.of(owner));
    verifyNoInteractions(classes);
  }

  @Test
  void pageValidationIdentifiesTheActualInvalidFieldWithoutQueryingTheStore() {
    when(directory.canReadClassrooms(tenant)).thenReturn(true);
    assertThatThrownBy(() -> service.inbox(tenant, -1, 20))
        .isInstanceOfSatisfying(
            ClassroomCollaboratorRejectedException.class,
            error -> {
              assertThat(error.code()).isEqualTo("VALIDATION_ERROR");
              assertThat(error.field()).isEqualTo("/page");
            });
    for (int size : List.of(0, 101)) {
      assertThatThrownBy(() -> service.inbox(tenant, 0, size))
          .isInstanceOfSatisfying(
              ClassroomCollaboratorRejectedException.class,
              error -> {
                assertThat(error.code()).isEqualTo("VALIDATION_ERROR");
                assertThat(error.field()).isEqualTo("/size");
              });
    }
    verifyNoInteractions(rows, classes);
  }

  @Test
  void membershipHookDelegatesOneTenantScopedBulkUpdateAndTruncatesItsClock() {
    Instant supplied = now.plusNanos(123456789);
    when(rows.revokeLiveForAccount(
            tenant.tenantId(),
            tenant.accountId(),
            owner,
            supplied.truncatedTo(java.time.temporal.ChronoUnit.MICROS)))
        .thenReturn(2);
    assertThat(service.revokeAllForMember(tenant.tenantId(), tenant.accountId(), owner, supplied))
        .isEqualTo(2);
    verify(rows)
        .revokeLiveForAccount(
            tenant.tenantId(),
            tenant.accountId(),
            owner,
            supplied.truncatedTo(java.time.temporal.ChronoUnit.MICROS));
    verifyNoMoreInteractions(rows);
  }
}
