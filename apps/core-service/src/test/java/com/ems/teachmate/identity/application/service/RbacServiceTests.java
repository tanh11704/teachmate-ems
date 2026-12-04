package com.ems.teachmate.identity.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anySet;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.application.service.AuditTrailRecorderService;
import com.ems.teachmate.audit.domain.model.AuditAction;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.audit.domain.model.AuditTarget;
import com.ems.teachmate.identity.application.port.out.AccessControlChangeStore;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.application.port.out.WorkspaceStore;
import com.ems.teachmate.identity.domain.exception.InvalidPermissionAssignmentException;
import com.ems.teachmate.identity.domain.model.AccessControlChange;
import com.ems.teachmate.identity.domain.model.AccessControlChangeType;
import com.ems.teachmate.identity.domain.model.AccessControlSnapshot;
import com.ems.teachmate.identity.domain.model.PermissionOverride;
import com.ems.teachmate.identity.domain.model.Portal;
import com.ems.teachmate.identity.domain.model.RoleDefinition;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class RbacServiceTests {
  private final AuditEntryStore audit = mock(AuditEntryStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final AccessControlChangeStore changes = mock(AccessControlChangeStore.class);
  private final UUID actor = UUID.randomUUID();
  private final UUID target = UUID.randomUUID();
  private final UUID workspace = UUID.randomUUID();
  private final Instant now = Instant.parse("2026-10-28T01:00:00Z");
  private RbacService service;
  private final RoleDefinition role =
      new RoleDefinition("REVIEWER", "Duyệt", "Mô tả", Portal.EDUCATOR, true);

  @BeforeEach
  void setup() {
    service =
        new RbacService(
            rbac,
            changes,
            mock(AccountStore.class),
            mock(WorkspaceStore.class),
            Clock.fixed(now, ZoneOffset.UTC),
            new AuditTrailRecorderService(audit, () -> "test-correlation"));
  }

  @Test
  void createdRoleRecordsActorAndSafeSnapshot() {
    when(rbac.createRole(any())).thenReturn(role);
    when(rbac.findPermissionsByRole("REVIEWER")).thenReturn(Set.of("QUESTION_READ"));
    service.createRole(
        actor, "REVIEWER", "Duyệt", "Mô tả", Portal.EDUCATOR, Set.of("QUESTION_READ"));
    AccessControlChange change = captured(AccessControlChangeType.ROLE_CREATED);
    assertTrail(
        "ROLE_CREATED",
        "ROLE",
        "REVIEWER",
        null,
        null,
        snapshot("Duyệt", "Mô tả", "EDUCATOR", Set.of("QUESTION_READ"), null, null));
    assertThat(change.roleCode()).isEqualTo("REVIEWER");
    assertThat(change.previousValue()).isNull();
    assertThat(change.newValue())
        .isEqualTo(
            new AccessControlSnapshot(
                "Duyệt", "Mô tả", Portal.EDUCATOR, Set.of("QUESTION_READ"), null, null));
  }

  @Test
  void updatedRoleLocksBeforeReadingPreviousMetadata() {
    when(rbac.existsRole("REVIEWER")).thenReturn(true);
    when(rbac.findAllRoles()).thenReturn(List.of(role));
    RoleDefinition updated =
        new RoleDefinition("REVIEWER", "Tên mới", "Mô tả", Portal.EDUCATOR, true);
    when(rbac.updateRole(any())).thenReturn(updated);
    service.updateRole(actor, "REVIEWER", "Tên mới", "Mô tả", Portal.EDUCATOR);
    AccessControlChange change = captured(AccessControlChangeType.ROLE_UPDATED);
    assertTrail(
        "ROLE_UPDATED",
        "ROLE",
        "REVIEWER",
        null,
        snapshot("Duyệt", "Mô tả", "EDUCATOR", null, null, null),
        snapshot("Tên mới", "Mô tả", "EDUCATOR", null, null, null));
    assertThat(change.previousValue().name()).isEqualTo("Duyệt");
    assertThat(change.newValue().name()).isEqualTo("Tên mới");
    assertThat(change.newValue().permissions()).isNull();
    InOrder order = inOrder(rbac, changes);
    order.verify(rbac).lockRole("REVIEWER");
    order.verify(rbac).findAllRoles();
    order.verify(rbac).updateRole(any());
    order.verify(changes).append(any());
  }

  @Test
  void permissionReplacementRecordsExactBeforeAndAfterUnderLock() {
    when(rbac.existsRole("REVIEWER")).thenReturn(true);
    when(rbac.findPermissionsByRole("REVIEWER"))
        .thenReturn(Set.of("QUESTION_READ"), Set.of("QUESTION_REVIEW"));
    service.replaceRolePermissions(actor, "REVIEWER", Set.of("QUESTION_REVIEW"));
    AccessControlChange change = captured(AccessControlChangeType.ROLE_PERMISSIONS_REPLACED);
    assertTrail(
        "ROLE_PERMISSIONS_REPLACED",
        "ROLE",
        "REVIEWER",
        null,
        snapshot(null, null, null, Set.of("QUESTION_READ"), null, null),
        snapshot(null, null, null, Set.of("QUESTION_REVIEW"), null, null));
    assertThat(change.previousValue().permissions()).containsExactly("QUESTION_READ");
    assertThat(change.newValue().permissions()).containsExactly("QUESTION_REVIEW");
    assertThat(change.roleCode()).isEqualTo("REVIEWER");
    InOrder order = inOrder(rbac, changes);
    order.verify(rbac).lockRole("REVIEWER");
    order.verify(rbac).findPermissionsByRole("REVIEWER");
    order.verify(rbac).replaceRolePermissions("REVIEWER", Set.of("QUESTION_REVIEW"));
    order.verify(rbac).findPermissionsByRole("REVIEWER");
    order.verify(changes).append(any());
  }

  @Test
  void overridesRecordTargetAndWorkspaceAndSeparateGrantsFromDenies() {
    when(rbac.findAccountOverrides(target, workspace))
        .thenReturn(
            List.of(new PermissionOverride("QUESTION_READ", PermissionOverride.Effect.DENY)),
            List.of(new PermissionOverride("CLASSROOM_MANAGE", PermissionOverride.Effect.GRANT)));
    service.replaceAccountOverrides(actor, target, workspace, Set.of("CLASSROOM_MANAGE"), Set.of());
    AccessControlChange change = captured(AccessControlChangeType.ACCOUNT_OVERRIDES_REPLACED);
    assertTrail(
        "ACCOUNT_OVERRIDES_REPLACED",
        "ACCOUNT",
        target.toString(),
        workspace,
        snapshot(null, null, null, null, Set.of(), Set.of("QUESTION_READ")),
        snapshot(null, null, null, null, Set.of("CLASSROOM_MANAGE"), Set.of()));
    assertThat(change.roleCode()).isNull();
    assertThat(change.targetAccountId()).isEqualTo(target);
    assertThat(change.workspaceId()).isEqualTo(workspace);
    assertThat(change.previousValue().denies()).containsExactly("QUESTION_READ");
    assertThat(change.previousValue().grants()).isEmpty();
    assertThat(change.newValue().grants()).containsExactly("CLASSROOM_MANAGE");
    assertThat(change.newValue().denies()).isEmpty();
    InOrder order = inOrder(rbac, changes);
    order.verify(rbac).lockActiveMemberships(target, workspace);
    order.verify(rbac).findAccountOverrides(target, workspace);
    order.verify(rbac).replaceAccountOverrides(any(), any(), anySet(), anySet());
    order.verify(rbac).findAccountOverrides(target, workspace);
    order.verify(changes).append(any());
  }

  @Test
  void validationFailuresNeverAppend() {
    when(rbac.existsRole("SYSTEM_ADMIN")).thenReturn(true);
    when(rbac.existsRole("REVIEWER")).thenReturn(true);
    assertThatThrownBy(() -> service.replaceRolePermissions(actor, "SYSTEM_ADMIN", Set.of()))
        .isInstanceOf(InvalidPermissionAssignmentException.class);
    assertThatThrownBy(
            () -> service.replaceRolePermissions(actor, "REVIEWER", Set.of("SYSTEM_MANAGE")))
        .isInstanceOf(InvalidPermissionAssignmentException.class);
    assertThatThrownBy(() -> service.replaceRolePermissions(actor, "MISSING", Set.of()))
        .isInstanceOf(InvalidPermissionAssignmentException.class);
    assertThatThrownBy(() -> service.updateRole(actor, "MISSING", "Tên", "", Portal.EDUCATOR))
        .isInstanceOf(InvalidPermissionAssignmentException.class);
    assertThatThrownBy(
            () ->
                service.replaceAccountOverrides(
                    actor, target, workspace, Set.of("SYSTEM_MANAGE"), Set.of()))
        .isInstanceOf(InvalidPermissionAssignmentException.class);
    assertThatThrownBy(
            () ->
                service.replaceAccountOverrides(
                    actor, target, workspace, Set.of(), Set.of("SYSTEM_MANAGE")))
        .isInstanceOf(InvalidPermissionAssignmentException.class);
    assertThatThrownBy(
            () ->
                service.replaceAccountOverrides(
                    actor, target, workspace, Set.of("QUESTION_READ"), Set.of("QUESTION_READ")))
        .isInstanceOf(InvalidPermissionAssignmentException.class);
    assertThatThrownBy(
            () ->
                service.createRole(
                    actor, "CUSTOM", "Tên", "", Portal.ADMIN, Set.of("SYSTEM_MANAGE")))
        .isInstanceOf(InvalidPermissionAssignmentException.class);
    verify(changes, never()).append(any());
    verifyNoInteractions(audit);
  }

  @Test
  void persistenceFailuresNeverAppend() {
    when(rbac.existsRole("REVIEWER")).thenReturn(true);
    doThrow(new InvalidPermissionAssignmentException("Permission không tồn tại."))
        .when(rbac)
        .replaceRolePermissions(anyString(), anySet());
    assertThatThrownBy(() -> service.replaceRolePermissions(actor, "REVIEWER", Set.of("UNKNOWN")))
        .isInstanceOf(InvalidPermissionAssignmentException.class);
    doThrow(new InvalidPermissionAssignmentException("Membership không hoạt động."))
        .when(rbac)
        .lockActiveMemberships(target, workspace);
    assertThatThrownBy(
            () -> service.replaceAccountOverrides(actor, target, workspace, Set.of(), Set.of()))
        .isInstanceOf(InvalidPermissionAssignmentException.class);
    when(rbac.createRole(any()))
        .thenThrow(new InvalidPermissionAssignmentException("Role đã tồn tại."));
    assertThatThrownBy(
            () -> service.createRole(actor, "REVIEWER", "Tên", "", Portal.EDUCATOR, Set.of()))
        .isInstanceOf(InvalidPermissionAssignmentException.class);
    verify(changes, never()).append(any());
    verifyNoInteractions(audit);
  }

  @Test
  void noOpSavesNeverAppend() {
    when(rbac.existsRole("REVIEWER")).thenReturn(true);
    when(rbac.findAllRoles()).thenReturn(List.of(role));
    when(rbac.updateRole(any())).thenReturn(role);
    when(rbac.findPermissionsByRole("REVIEWER")).thenReturn(Set.of("QUESTION_READ"));
    when(rbac.findAccountOverrides(target, workspace)).thenReturn(List.of());
    service.updateRole(actor, "REVIEWER", role.name(), role.description(), role.portal());
    service.replaceRolePermissions(actor, "REVIEWER", Set.of("QUESTION_READ"));
    service.replaceAccountOverrides(actor, target, workspace, Set.of(), Set.of());
    verify(changes, never()).append(any());
    verifyNoInteractions(audit);
  }

  private void assertTrail(
      String action,
      String type,
      String id,
      UUID tenant,
      Map<String, Object> before,
      Map<String, Object> after) {
    ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
    InOrder order = inOrder(changes, audit);
    order.verify(changes).append(any());
    order.verify(audit).append(entry.capture());
    assertThat(entry.getValue())
        .usingRecursiveComparison()
        .ignoringFields("id")
        .isEqualTo(
            new AuditEntry(
                UUID.randomUUID(),
                now,
                AuditSource.ACCESS_CONTROL,
                new AuditAction(action),
                actor,
                tenant,
                new AuditTarget(type, id),
                "test-correlation",
                null,
                before,
                after));
  }

  private Map<String, Object> snapshot(
      String name,
      String description,
      String portal,
      Set<String> permissions,
      Set<String> grants,
      Set<String> denies) {
    Map<String, Object> snapshot = new LinkedHashMap<>();
    snapshot.put("name", name);
    snapshot.put("description", description);
    snapshot.put("portal", portal);
    snapshot.put("permissions", permissions);
    snapshot.put("grants", grants);
    snapshot.put("denies", denies);
    return snapshot;
  }

  private AccessControlChange captured(AccessControlChangeType type) {
    ArgumentCaptor<AccessControlChange> captor = ArgumentCaptor.forClass(AccessControlChange.class);
    verify(changes).append(captor.capture());
    AccessControlChange change = captor.getValue();
    assertThat(change.actorAccountId()).isEqualTo(actor);
    assertThat(change.changeType()).isEqualTo(type);
    assertThat(change.changedAt()).isEqualTo(now);
    assertThat(change.id()).isNotNull();
    return change;
  }
}
