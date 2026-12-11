package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.out.*;
import com.ems.teachmate.classroom.application.query.*;
import com.ems.teachmate.classroom.application.service.StudentGroupService;
import com.ems.teachmate.classroom.domain.exception.*;
import com.ems.teachmate.classroom.domain.model.*;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class StudentGroupServiceTests {
  private final ClassroomAccess access = mock(ClassroomAccess.class);
  private final EnrollmentLifecycleStore lifecycle = mock(EnrollmentLifecycleStore.class);
  private final StudentGroupStore groups = mock(StudentGroupStore.class);
  private final AccountDirectoryUseCase accounts = mock(AccountDirectoryUseCase.class);
  private final Instant now = Instant.parse("2026-11-26T00:00:00Z");
  private final StudentGroupService service =
      new StudentGroupService(
          access, lifecycle, groups, accounts, Clock.fixed(now, ZoneOffset.UTC));
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "groups-test");
  private final UUID classroomId = UUID.randomUUID();
  private final UUID groupId = UUID.randomUUID();
  private final StudentGroup group = new StudentGroup(groupId, classroomId, "Nhóm 1", now, now);

  private void setup() {
    when(lifecycle.lockClass(tenant, classroomId))
        .thenReturn(
            new JoinTarget(
                classroomId,
                tenant.tenantId(),
                "Lớp",
                "Toán",
                null,
                ClassroomStatus.ACTIVE,
                null,
                null));
    when(groups.find(tenant.tenantId(), classroomId, groupId)).thenReturn(Optional.of(group));
    when(accounts.studentsByIds(eq(tenant), anyList())).thenReturn(Map.of());
  }

  @Test
  void accessPrecedesLockAndArchivedWritesAreRejected() {
    when(lifecycle.lockClass(tenant, classroomId))
        .thenReturn(
            new JoinTarget(
                classroomId,
                tenant.tenantId(),
                "Lớp",
                "Toán",
                null,
                ClassroomStatus.ARCHIVED,
                null,
                null));
    assertThatThrownBy(() -> service.create(tenant, classroomId, "Nhóm 2"))
        .isInstanceOf(ArchivedClassroomModificationException.class);
    InOrder order = inOrder(access, lifecycle);
    order.verify(access).requireManageable(tenant, classroomId);
    order.verify(lifecycle).lockClass(tenant, classroomId);
    verifyNoInteractions(groups);
  }

  @Test
  void rejectsNameConflict() {
    setup();
    when(groups.nameTaken(tenant.tenantId(), classroomId, "Nhóm 2", null)).thenReturn(true);
    assertThatThrownBy(() -> service.create(tenant, classroomId, "Nhóm 2"))
        .isInstanceOf(StudentGroupRejectedException.class)
        .hasMessage(StudentGroupRejection.NAME_TAKEN.message());
    verify(groups, never()).create(any(), any(), any(), any());
  }

  @Test
  void invalidEnrollmentRejectsWholeBatch() {
    setup();
    UUID first = UUID.randomUUID();
    UUID other = UUID.randomUUID();
    when(groups.activeEnrollmentStudents(eq(tenant.tenantId()), eq(classroomId), anyCollection()))
        .thenReturn(Map.of(first, UUID.randomUUID()));
    assertThatThrownBy(
            () -> service.addMembers(tenant, classroomId, groupId, List.of(first, other)))
        .isInstanceOf(StudentGroupRejectedException.class);
    verify(groups, never()).addMembers(any(), any(), any(), anyMap(), any());
  }

  @Test
  void duplicateAndExistingMembershipsAreIdempotent() {
    setup();
    UUID id = UUID.randomUUID();
    when(groups.activeEnrollmentStudents(eq(tenant.tenantId()), eq(classroomId), anyCollection()))
        .thenReturn(Map.of(id, UUID.randomUUID()));
    when(groups.activeMemberEnrollmentIds(tenant.tenantId(), groupId)).thenReturn(Set.of(id));
    service.addMembers(tenant, classroomId, groupId, List.of(id, id));
    verify(groups, never()).addMembers(any(), any(), any(), anyMap(), any());
  }

  @Test
  void detailBatchesIdentityAndCountsOnlyActiveEnrollment() {
    setup();
    UUID student = UUID.randomUUID();
    when(groups.activeMembers(tenant.tenantId(), groupId))
        .thenReturn(
            List.of(
                new StudentGroupMemberRow(
                    UUID.randomUUID(), student, EnrollmentStatus.REMOVED, now)));
    StudentGroupView view = service.detail(tenant, classroomId, groupId);
    assertThat(view.memberCount()).isZero();
    assertThat(view.members().getFirst().enrollmentStatus()).isEqualTo("REMOVED");
    assertThat(view.members().getFirst().studentEmail()).isNull();
    verify(accounts).studentsByIds(tenant, List.of(student));
    verifyNoMoreInteractions(accounts);
  }

  @Test
  void emptyRecipientsAndHistoricalMembershipAreDelegated() {
    setup();
    assertThat(service.currentRecipientStudentIds(tenant, classroomId, groupId)).isEmpty();
    service.memberStudentIdsAt(tenant, classroomId, groupId, now);
    verify(groups).membersAt(tenant.tenantId(), groupId, now);
  }

  @Test
  void sameNameDoesNotUpdateAudit() {
    setup();
    service.rename(tenant, classroomId, groupId, " Nhóm 1 ");
    verify(groups, never()).rename(any(), any(), any(), any(), any());
  }

  @Test
  void denialStopsReadsAndWrites() {
    doThrow(new ClassroomAccessDeniedException()).when(access).requireReadable(tenant, classroomId);
    doThrow(new ClassroomAccessDeniedException())
        .when(access)
        .requireManageable(tenant, classroomId);
    assertThatThrownBy(() -> service.detail(tenant, classroomId, groupId))
        .isInstanceOf(ClassroomAccessDeniedException.class);
    assertThatThrownBy(() -> service.create(tenant, classroomId, "Nhóm"))
        .isInstanceOf(ClassroomAccessDeniedException.class);
    verifyNoInteractions(groups, lifecycle, accounts);
  }

  @Test
  void missingGroupIsNotFound() {
    assertThatThrownBy(() -> service.detail(tenant, classroomId, groupId))
        .isInstanceOf(StudentGroupNotFoundException.class);
  }
}
