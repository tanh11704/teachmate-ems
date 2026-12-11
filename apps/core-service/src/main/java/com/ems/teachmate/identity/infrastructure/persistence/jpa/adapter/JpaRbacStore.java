package com.ems.teachmate.identity.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.exception.InvalidPermissionAssignmentException;
import com.ems.teachmate.identity.domain.model.AdminAccountTarget;
import com.ems.teachmate.identity.domain.model.AdminAccountTarget.Workspace;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.identity.domain.model.PermissionDefinition;
import com.ems.teachmate.identity.domain.model.PermissionOverride;
import com.ems.teachmate.identity.domain.model.PermissionOverride.Effect;
import com.ems.teachmate.identity.domain.model.Portal;
import com.ems.teachmate.identity.domain.model.RoleDefinition;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AccountEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AccountPermissionOverrideEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.MembershipEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.RoleEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.RolePermissionEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.WorkspaceEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper.RbacMapper;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaAccountPermissionOverrideRepository;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaAccountRepository;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaMembershipRepository;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaPermissionRepository;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaRolePermissionRepository;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaRoleRepository;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaWorkspaceRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaRbacStore implements RbacStore {
  private final JpaPermissionRepository permissions;
  private final JpaAccountRepository accounts;
  private final JpaRoleRepository roles;
  private final JpaRolePermissionRepository rolePermissions;
  private final JpaAccountPermissionOverrideRepository overrides;
  private final JpaMembershipRepository memberships;
  private final JpaWorkspaceRepository workspaces;
  private final RbacMapper mapper;
  private final org.springframework.jdbc.core.JdbcTemplate jdbc;

  @Override
  public boolean hasPlatformPermission(UUID accountId, String permissionCode) {
    return permissions.existsPlatformPermission(accountId, permissionCode);
  }

  @Override
  public List<UUID> lockActivePlatformAdminAccounts() {
    // Serialize all account-lock operations before reading current account statuses.
    List<UUID> ids =
        jdbc.query(
            """
      SELECT m.account_id FROM identity.memberships m
      JOIN organization.workspaces w ON w.id=m.workspace_id AND w.type='PLATFORM'
      WHERE m.role='SYSTEM_ADMIN' AND m.status='ACTIVE' ORDER BY m.id FOR UPDATE OF m
      """,
            (rs, row) -> rs.getObject(1, UUID.class));
    return ids.stream()
        .distinct()
        .filter(
            id ->
                Boolean.TRUE.equals(
                    jdbc.queryForObject(
                        "SELECT status='ACTIVE' FROM identity.accounts WHERE id=?",
                        Boolean.class,
                        id)))
        .toList();
  }

  @Override
  public void lockRole(String roleCode) {
    roles
        .findWithLockByCode(roleCode)
        .orElseThrow(
            () -> new InvalidPermissionAssignmentException("Role không tồn tại: " + roleCode));
  }

  @Override
  public void lockActiveMemberships(UUID accountId, UUID workspaceId) {
    if (memberships
        .findWithLockByAccountIdAndWorkspaceIdAndStatusOrderById(
            accountId, workspaceId, MembershipStatus.ACTIVE)
        .isEmpty())
      throw new InvalidPermissionAssignmentException(
          "Tài khoản không có membership hoạt động trong workspace này.");
  }

  @Override
  public List<PermissionDefinition> findAllPermissions() {
    return permissions.findAll().stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<RoleDefinition> findAllRoles() {
    return roles.findAll().stream()
        .sorted(java.util.Comparator.comparing(value -> value.getCode()))
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<AdminAccountTarget> searchAccountsByEmail(String email) {
    List<AccountEntity> matched = accounts.findTop20ByEmailContainingIgnoreCaseOrderByEmail(email);
    if (matched.isEmpty()) return List.of();
    List<UUID> accountIds = matched.stream().map(value -> value.getId()).toList();
    List<MembershipEntity> active =
        memberships.findByAccountIdInAndStatus(accountIds, MembershipStatus.ACTIVE);
    List<UUID> workspaceIds =
        active.stream().map(value -> value.getWorkspaceId()).distinct().toList();
    Map<UUID, WorkspaceEntity> workspaceById =
        workspaces.findAllById(workspaceIds).stream()
            .collect(java.util.stream.Collectors.toMap(value -> value.getId(), value -> value));
    return matched.stream()
        .map(
            account -> {
              Map<UUID, Set<String>> effectivePermissions =
                  findEffectiveByAccountId(account.getId());
              List<Workspace> targets =
                  active.stream()
                      .filter(value -> value.getAccountId().equals(account.getId()))
                      .collect(
                          java.util.stream.Collectors.groupingBy(
                              value -> value.getWorkspaceId(),
                              java.util.LinkedHashMap::new,
                              java.util.stream.Collectors.mapping(
                                  value -> value.getRole(),
                                  java.util.stream.Collectors.toCollection(LinkedHashSet::new))))
                      .entrySet()
                      .stream()
                      .map(
                          entry ->
                              new AdminAccountTarget.Workspace(
                                  entry.getKey(),
                                  workspaceById.get(entry.getKey()).getName(),
                                  entry.getValue(),
                                  entry.getValue().stream()
                                      .flatMap(roleCode -> findPermissionsByRole(roleCode).stream())
                                      .collect(
                                          java.util.stream.Collectors.toCollection(
                                              LinkedHashSet::new)),
                                  effectivePermissions.getOrDefault(
                                      entry.getKey(), java.util.Set.of())))
                      .toList();
              return new AdminAccountTarget(
                  account.getId(), account.getEmail(), account.getStatus(), targets);
            })
        .toList();
  }

  @Override
  public RoleDefinition createRole(RoleDefinition role) {
    if (roles.existsById(role.code()))
      throw new InvalidPermissionAssignmentException("Mã role đã tồn tại.");
    return mapper.toDomain(roles.save(mapper.toEntity(role)));
  }

  @Override
  public RoleDefinition updateRole(RoleDefinition role) {
    RoleEntity current =
        roles
            .findById(role.code())
            .orElseThrow(() -> new InvalidPermissionAssignmentException("Role không tồn tại."));
    current.setName(role.name());
    current.setDescription(role.description());
    current.setPortal(role.portal());
    return mapper.toDomain(roles.save(current));
  }

  @Override
  public boolean existsRole(String roleCode) {
    return roles.existsById(roleCode);
  }

  @Override
  public boolean roleAllowsPortal(String roleCode, Portal portal) {
    return roles.existsByCodeAndPortal(roleCode, portal);
  }

  @Override
  public Portal findPortalByRole(String roleCode) {
    return roles
        .findById(roleCode)
        .map(value -> value.getPortal())
        .orElseThrow(
            () -> new InvalidPermissionAssignmentException("Role không tồn tại: " + roleCode));
  }

  @Override
  public Set<String> findPermissionsByRole(String roleCode) {
    LinkedHashSet<String> result = new LinkedHashSet<String>();
    rolePermissions.findAllByIdRoleCodeOrderByIdPermissionCode(roleCode).stream()
        .map(value -> value.getId().getPermissionCode())
        .forEach(result::add);
    return result;
  }

  @Override
  public void replaceRolePermissions(String roleCode, Set<String> permissionCodes) {
    requireRole(roleCode);
    validate(permissionCodes);
    rolePermissions.deleteAllByIdRoleCode(roleCode);
    rolePermissions.saveAll(
        permissionCodes.stream().map(code -> new RolePermissionEntity(roleCode, code)).toList());
  }

  @Override
  public Map<UUID, Set<String>> findEffectiveByAccountId(UUID accountId) {
    LinkedHashMap<UUID, Set<String>> result = new LinkedHashMap<UUID, Set<String>>();
    permissions
        .findEffectiveByAccountId(accountId)
        .forEach(
            row ->
                result
                    .computeIfAbsent(row.getWorkspaceId(), ignored -> new LinkedHashSet<>())
                    .add(row.getPermissionCode()));
    return result;
  }

  @Override
  public boolean hasEffectivePermission(UUID accountId, UUID workspaceId, String permissionCode) {
    return permissions.existsEffective(accountId, workspaceId, permissionCode);
  }

  @Override
  public List<UUID> findActiveAccountsWithPermission(UUID workspaceId, String permissionCode) {
    return permissions.findActiveAccountsWithPermission(workspaceId, permissionCode);
  }

  @Override
  public List<PermissionOverride> findAccountOverrides(UUID accountId, UUID workspaceId) {
    return overrides
        .findAllByIdAccountIdAndIdWorkspaceIdOrderByIdPermissionCode(accountId, workspaceId)
        .stream()
        .map(value -> new PermissionOverride(value.getId().getPermissionCode(), value.getEffect()))
        .toList();
  }

  @Override
  public void replaceAccountOverrides(
      UUID accountId, UUID workspaceId, Set<String> grants, Set<String> denies) {
    LinkedHashSet<String> overlap = new LinkedHashSet<>(grants);
    overlap.retainAll(denies);
    if (!overlap.isEmpty())
      throw new InvalidPermissionAssignmentException(
          "Một quyền không thể đồng thời được cấp và từ chối.");
    LinkedHashSet<String> all = new LinkedHashSet<>(grants);
    all.addAll(denies);
    validate(all);
    if (!memberships.existsByAccountIdAndWorkspaceIdAndStatus(
        accountId, workspaceId, MembershipStatus.ACTIVE))
      throw new InvalidPermissionAssignmentException(
          "Tài khoản không có membership hoạt động trong workspace này.");
    overrides.deleteAllByIdAccountIdAndIdWorkspaceId(accountId, workspaceId);
    ArrayList<AccountPermissionOverrideEntity> values =
        new ArrayList<AccountPermissionOverrideEntity>();
    grants.forEach(
        code ->
            values.add(
                new AccountPermissionOverrideEntity(accountId, workspaceId, code, Effect.GRANT)));
    denies.forEach(
        code ->
            values.add(
                new AccountPermissionOverrideEntity(accountId, workspaceId, code, Effect.DENY)));
    overrides.saveAll(values);
  }

  private void requireRole(String roleCode) {
    if (!roles.existsById(roleCode))
      throw new InvalidPermissionAssignmentException("Role không tồn tại: " + roleCode);
  }

  private void validate(Set<String> permissionCodes) {
    LinkedHashSet<String> unknown = new LinkedHashSet<>(permissionCodes);
    unknown.removeAll(
        permissions.findAllById(permissionCodes).stream().map(value -> value.getCode()).toList());
    if (!unknown.isEmpty())
      throw new InvalidPermissionAssignmentException("Permission không tồn tại: " + unknown);
  }
}
