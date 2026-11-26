package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.classroom.domain.exception.ClassroomCollaboratorRejectedException;
import com.ems.teachmate.classroom.domain.model.*;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ClassroomAccessLevelTest {
  @Test
  void applicationChecksTheCurrentGrantAndMembershipOnEveryCall() {
    com.ems.teachmate.classroom.application.port.out.ClassroomStore classes =
        mock(com.ems.teachmate.classroom.application.port.out.ClassroomStore.class);
    com.ems.teachmate.classroom.application.port.out.ClassroomCollaboratorStore grants =
        mock(com.ems.teachmate.classroom.application.port.out.ClassroomCollaboratorStore.class);
    com.ems.teachmate.identity.application.port.out.MembershipStore memberships =
        mock(com.ems.teachmate.identity.application.port.out.MembershipStore.class);
    com.ems.teachmate.identity.application.port.out.RbacStore rbac =
        mock(com.ems.teachmate.identity.application.port.out.RbacStore.class);
    com.ems.teachmate.tenancy.domain.TenantContext tenant =
        new com.ems.teachmate.tenancy.domain.TenantContext(
            UUID.randomUUID(), UUID.randomUUID(), "access-test");
    UUID cls = UUID.randomUUID();
    Instant now = Instant.now();
    when(classes.findById(tenant, cls))
        .thenReturn(
            java.util.Optional.of(
                new Classroom(
                    cls,
                    tenant.tenantId(),
                    UUID.randomUUID(),
                    "Lớp",
                    "Toán",
                    null,
                    null,
                    "ABCD2345",
                    ClassroomStatus.ACTIVE,
                    now,
                    now,
                    null)));
    when(memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "TEACHER"))
        .thenReturn(true);
    when(rbac.hasEffectivePermission(eq(tenant.accountId()), eq(tenant.tenantId()), anyString()))
        .thenReturn(true);
    com.ems.teachmate.classroom.application.service.ClassroomService service =
        new com.ems.teachmate.classroom.application.service.ClassroomService(
            classes,
            grants,
            memberships,
            rbac,
            mock(com.ems.teachmate.events.application.port.out.DomainEventPublisher.class),
            mock(com.ems.teachmate.classroom.application.service.JoinCodeGenerator.class),
            mock(
                com.ems.teachmate.subscription.application.port.in.TenantEntitlementUseCase.class));
    assertThatThrownBy(() -> service.requireReadable(tenant, cls))
        .isInstanceOf(
            com.ems.teachmate.classroom.domain.exception.ClassroomNotFoundException.class);
    when(grants.activeRole(tenant.tenantId(), cls, tenant.accountId()))
        .thenReturn(java.util.Optional.of(CollaboratorRole.ASSISTANT));
    assertThat(service.requireReadable(tenant, cls)).isEqualTo(ClassroomAccessLevel.ASSISTANT);
    assertThatThrownBy(() -> service.requireManageable(tenant, cls))
        .isInstanceOf(
            com.ems.teachmate.classroom.domain.exception.ClassroomAccessDeniedException.class);
    when(grants.activeRole(tenant.tenantId(), cls, tenant.accountId()))
        .thenReturn(java.util.Optional.of(CollaboratorRole.CO_TEACHER));
    service.requireManageable(tenant, cls);
    assertThatThrownBy(() -> service.requireAdministrable(tenant, cls))
        .isInstanceOf(
            com.ems.teachmate.classroom.domain.exception.ClassroomAccessDeniedException.class);
    when(grants.activeRole(tenant.tenantId(), cls, tenant.accountId()))
        .thenReturn(java.util.Optional.empty());
    assertThatThrownBy(() -> service.requireReadable(tenant, cls))
        .isInstanceOf(
            com.ems.teachmate.classroom.domain.exception.ClassroomNotFoundException.class);
    when(memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "TEACHER"))
        .thenReturn(false);
    assertThatThrownBy(() -> service.requireReadable(tenant, cls))
        .isInstanceOf(
            com.ems.teachmate.classroom.domain.exception.TeacherWorkspaceAccessDeniedException
                .class);
  }

  @Test
  void matrix() {
    for (ClassroomAccessLevel level : ClassroomAccessLevel.values()) {
      assertThat(level.canRead()).isTrue();
      assertThat(level.canManageStudents()).isEqualTo(level != ClassroomAccessLevel.ASSISTANT);
      assertThat(level.canAdminister())
          .isEqualTo(
              level == ClassroomAccessLevel.OWNER || level == ClassroomAccessLevel.WORKSPACE_ADMIN);
    }
  }

  @Test
  void transitionsAndExact168HourBoundary() {
    Instant now = Instant.parse("2026-11-25T00:00:00Z");
    UUID actor = UUID.randomUUID();
    ClassroomCollaborator row =
        ClassroomCollaborator.invite(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            CollaboratorRole.ASSISTANT,
            actor,
            now);
    assertThat(row.expiresAt()).isEqualTo(now.plus(Duration.ofHours(168)));
    assertThat(row.pendingAt(row.expiresAt().minusNanos(1))).isTrue();
    assertThat(row.pendingAt(row.expiresAt())).isFalse();
    assertThatThrownBy(() -> row.accept(row.expiresAt()))
        .isInstanceOf(ClassroomCollaboratorRejectedException.class)
        .extracting("code")
        .isEqualTo("CLASSROOM_COLLABORATION_EXPIRED");
    ClassroomCollaborator accepted = row.accept(now);
    assertThat(accepted.accept(now)).isEqualTo(accepted);
    ClassroomCollaborator revoked = accepted.revoke(actor, now);
    assertThat(revoked.revoke(actor, now)).isEqualTo(revoked);
    assertThatThrownBy(() -> revoked.accept(now))
        .isInstanceOf(ClassroomCollaboratorRejectedException.class);
    assertThat(row.decline(now).status()).isEqualTo(CollaboratorStatus.DECLINED);
    assertThat(row.expire().status()).isEqualTo(CollaboratorStatus.EXPIRED);
  }
}
