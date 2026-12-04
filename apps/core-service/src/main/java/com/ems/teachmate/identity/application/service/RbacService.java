package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.identity.application.port.in.RbacUseCase;
import com.ems.teachmate.identity.application.port.out.AccessControlChangeStore;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.application.port.out.WorkspaceStore;
import com.ems.teachmate.identity.application.query.AccessControlChangeCursor;
import com.ems.teachmate.identity.application.query.AccessControlChangePage;
import com.ems.teachmate.identity.application.query.AccessControlChangeQuery;
import com.ems.teachmate.identity.application.query.AccessControlChangeView;
import com.ems.teachmate.identity.application.query.AccessControlChangeViewPage;
import com.ems.teachmate.identity.domain.exception.InvalidPermissionAssignmentException;
import com.ems.teachmate.identity.domain.model.AccessControlChange;
import com.ems.teachmate.identity.domain.model.AccessControlChangeType;
import com.ems.teachmate.identity.domain.model.AccessControlSnapshot;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AdminAccountTarget;
import com.ems.teachmate.identity.domain.model.PermissionDefinition;
import com.ems.teachmate.identity.domain.model.PermissionOverride;
import com.ems.teachmate.identity.domain.model.Portal;
import com.ems.teachmate.identity.domain.model.RoleDefinition;
import com.ems.teachmate.identity.domain.model.WorkspaceProfile;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@PreAuthorize("hasAuthority('PERMISSION_SYSTEM_MANAGE')")
public class RbacService implements RbacUseCase {
  private static final String SYSTEM_MANAGE = "SYSTEM_MANAGE";
  private final RbacStore rbac;
  private final AccessControlChangeStore changes;
  private final AccountStore accounts;
  private final WorkspaceStore workspaces;
  private final Clock clock;
  private final AuditTrailRecorder recorder;

  public RbacService(
      RbacStore rbac,
      AccessControlChangeStore changes,
      AccountStore accounts,
      WorkspaceStore workspaces,
      Clock clock,
      AuditTrailRecorder recorder) {
    this.rbac = rbac;
    this.changes = changes;
    this.accounts = accounts;
    this.workspaces = workspaces;
    this.clock = clock;
    this.recorder = recorder;
  }

  @Override
  @Transactional(readOnly = true)
  public List<PermissionDefinition> listPermissions() {
    return rbac.findAllPermissions();
  }

  @Override
  @Transactional(readOnly = true)
  public List<RoleDefinition> listRoles() {
    return rbac.findAllRoles();
  }

  @Override
  @Transactional(readOnly = true)
  public List<AdminAccountTarget> searchAccounts(String email) {
    String normalized = email == null ? "" : email.trim();
    if (normalized.length() < 3)
      throw new InvalidPermissionAssignmentException(
          "Vui lòng nhập ít nhất 3 ký tự email để tìm kiếm.");
    return rbac.searchAccountsByEmail(normalized);
  }

  @Override
  @Transactional
  public RoleDefinition createRole(
      UUID actorAccountId,
      String code,
      String name,
      String description,
      Portal portal,
      Set<String> permissionCodes) {
    String normalized = code.trim().toUpperCase(Locale.ROOT);
    validateRolePermissions(normalized, permissionCodes);
    RoleDefinition created =
        rbac.createRole(
            new RoleDefinition(normalized, name.trim(), description.trim(), portal, false));
    rbac.replaceRolePermissions(normalized, Set.copyOf(permissionCodes));
    append(
        actorAccountId,
        AccessControlChangeType.ROLE_CREATED,
        normalized,
        null,
        null,
        null,
        new AccessControlSnapshot(
            created.name(),
            created.description(),
            created.portal(),
            rbac.findPermissionsByRole(normalized),
            null,
            null));
    return created;
  }

  @Override
  @Transactional
  public RoleDefinition updateRole(
      UUID actorAccountId, String code, String name, String description, Portal portal) {
    requireRole(code);
    rbac.lockRole(code);
    RoleDefinition current =
        rbac.findAllRoles().stream()
            .filter(role -> role.code().equals(code))
            .findFirst()
            .orElseThrow(
                () -> new InvalidPermissionAssignmentException("Role không tồn tại: " + code));
    RoleDefinition updated =
        rbac.updateRole(
            new RoleDefinition(
                code, name.trim(), description.trim(), portal, current.systemRole()));
    append(
        actorAccountId,
        AccessControlChangeType.ROLE_UPDATED,
        code,
        null,
        null,
        roleSnapshot(current),
        roleSnapshot(updated));
    return updated;
  }

  @Override
  @Transactional(readOnly = true)
  public Set<String> getRolePermissions(String roleCode) {
    requireRole(roleCode);
    return rbac.findPermissionsByRole(roleCode);
  }

  @Override
  @Transactional
  public Set<String> replaceRolePermissions(
      UUID actorAccountId, String roleCode, Set<String> permissionCodes) {
    requireRole(roleCode);
    validateRolePermissions(roleCode, permissionCodes);
    rbac.lockRole(roleCode);
    AccessControlSnapshot previous = permissionsSnapshot(rbac.findPermissionsByRole(roleCode));
    rbac.replaceRolePermissions(roleCode, Set.copyOf(permissionCodes));
    Set<String> updated = rbac.findPermissionsByRole(roleCode);
    append(
        actorAccountId,
        AccessControlChangeType.ROLE_PERMISSIONS_REPLACED,
        roleCode,
        null,
        null,
        previous,
        permissionsSnapshot(updated));
    return updated;
  }

  @Override
  @Transactional(readOnly = true)
  public List<PermissionOverride> getAccountOverrides(UUID accountId, UUID workspaceId) {
    return rbac.findAccountOverrides(accountId, workspaceId);
  }

  @Override
  @Transactional
  public List<PermissionOverride> replaceAccountOverrides(
      UUID actorAccountId,
      UUID accountId,
      UUID workspaceId,
      Set<String> grants,
      Set<String> denies) {
    if (grants.contains(SYSTEM_MANAGE) || denies.contains(SYSTEM_MANAGE))
      throw new InvalidPermissionAssignmentException(
          "SYSTEM_MANAGE không hỗ trợ override theo account hoặc workspace.");
    if (!Collections.disjoint(grants, denies))
      throw new InvalidPermissionAssignmentException(
          "Một quyền không thể đồng thời được cấp và từ chối.");
    rbac.lockActiveMemberships(accountId, workspaceId);
    AccessControlSnapshot previous =
        overridesSnapshot(rbac.findAccountOverrides(accountId, workspaceId));
    rbac.replaceAccountOverrides(accountId, workspaceId, Set.copyOf(grants), Set.copyOf(denies));
    List<PermissionOverride> updated = rbac.findAccountOverrides(accountId, workspaceId);
    append(
        actorAccountId,
        AccessControlChangeType.ACCOUNT_OVERRIDES_REPLACED,
        null,
        accountId,
        workspaceId,
        previous,
        overridesSnapshot(updated));
    return updated;
  }

  @Override
  @Transactional(readOnly = true)
  public AccessControlChangeViewPage listAuditEvents(
      UUID targetAccountId, String roleCode, int limit, AccessControlChangeCursor cursor) {
    if (limit < 1 || limit > 100)
      throw new InvalidPermissionAssignmentException("Số lượng bản ghi phải từ 1 đến 100.");
    AccessControlChangePage page =
        changes.find(new AccessControlChangeQuery(targetAccountId, roleCode, limit, cursor));
    Set<UUID> accountIds =
        page.items().stream()
            .flatMap(c -> Stream.of(c.actorAccountId(), c.targetAccountId()))
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    Map<UUID, String> emails =
        accounts.findAllById(accountIds).stream()
            .collect(Collectors.toMap(Account::id, Account::email));
    Map<UUID, WorkspaceProfile> workspaceById =
        workspaces.findByIds(
            page.items().stream()
                .map(AccessControlChange::workspaceId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
    return new AccessControlChangeViewPage(
        page.items().stream()
            .map(
                c ->
                    new AccessControlChangeView(
                        c.id(),
                        c.changeType(),
                        c.actorAccountId(),
                        emails.get(c.actorAccountId()),
                        c.roleCode(),
                        c.targetAccountId(),
                        emails.get(c.targetAccountId()),
                        c.workspaceId(),
                        c.workspaceId() != null && workspaceById.containsKey(c.workspaceId())
                            ? workspaceById.get(c.workspaceId()).name()
                            : null,
                        c.previousValue(),
                        c.newValue(),
                        c.changedAt()))
            .toList(),
        page.nextCursor());
  }

  private void append(
      UUID actor,
      AccessControlChangeType type,
      String role,
      UUID target,
      UUID workspace,
      AccessControlSnapshot previous,
      AccessControlSnapshot updated) {
    if (!Objects.equals(previous, updated)) {
      Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
      changes.append(
          new AccessControlChange(
              UUID.randomUUID(), actor, type, role, target, workspace, previous, updated, now));
      recorder.record(
          new RecordAuditCommand(
              AuditSource.ACCESS_CONTROL,
              type.name(),
              actor,
              workspace,
              role != null ? "ROLE" : "ACCOUNT",
              role != null ? role : target.toString(),
              null,
              auditSnapshot(previous),
              auditSnapshot(updated),
              now));
    }
  }

  private Map<String, Object> auditSnapshot(AccessControlSnapshot snapshot) {
    if (snapshot == null) return null;
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("name", snapshot.name());
    values.put("description", snapshot.description());
    values.put("portal", snapshot.portal() == null ? null : snapshot.portal().name());
    values.put("permissions", snapshot.permissions());
    values.put("grants", snapshot.grants());
    values.put("denies", snapshot.denies());
    return values;
  }

  private AccessControlSnapshot roleSnapshot(RoleDefinition role) {
    return new AccessControlSnapshot(
        role.name(), role.description(), role.portal(), null, null, null);
  }

  private AccessControlSnapshot permissionsSnapshot(Set<String> permissions) {
    return new AccessControlSnapshot(null, null, null, permissions, null, null);
  }

  private AccessControlSnapshot overridesSnapshot(List<PermissionOverride> overrides) {
    return new AccessControlSnapshot(
        null,
        null,
        null,
        null,
        overrides.stream()
            .filter(p -> p.effect() == PermissionOverride.Effect.GRANT)
            .map(PermissionOverride::permissionCode)
            .collect(Collectors.toSet()),
        overrides.stream()
            .filter(p -> p.effect() == PermissionOverride.Effect.DENY)
            .map(PermissionOverride::permissionCode)
            .collect(Collectors.toSet()));
  }

  private void validateRolePermissions(String roleCode, Set<String> permissionCodes) {
    if (roleCode.equals("SYSTEM_ADMIN") && !permissionCodes.contains(SYSTEM_MANAGE))
      throw new InvalidPermissionAssignmentException(
          "SYSTEM_ADMIN luôn phải giữ quyền SYSTEM_MANAGE để tránh khóa quản trị hệ thống.");
    if (!roleCode.equals("SYSTEM_ADMIN") && permissionCodes.contains(SYSTEM_MANAGE))
      throw new InvalidPermissionAssignmentException(
          "SYSTEM_MANAGE chỉ có thể được gán cho role SYSTEM_ADMIN.");
  }

  private void requireRole(String roleCode) {
    if (!rbac.existsRole(roleCode))
      throw new InvalidPermissionAssignmentException("Role không tồn tại: " + roleCode);
  }
}
