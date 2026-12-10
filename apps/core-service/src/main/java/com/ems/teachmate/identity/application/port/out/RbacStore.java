package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.AdminAccountTarget;
import com.ems.teachmate.identity.domain.model.PermissionDefinition;
import com.ems.teachmate.identity.domain.model.PermissionOverride;
import com.ems.teachmate.identity.domain.model.Portal;
import com.ems.teachmate.identity.domain.model.RoleDefinition;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface RbacStore {
  boolean hasPlatformPermission(UUID accountId, String permissionCode);

  List<UUID> lockActivePlatformAdminAccounts();

  void lockRole(String roleCode);

  void lockActiveMemberships(UUID accountId, UUID workspaceId);

  List<PermissionDefinition> findAllPermissions();

  List<RoleDefinition> findAllRoles();

  List<AdminAccountTarget> searchAccountsByEmail(String email);

  RoleDefinition createRole(RoleDefinition role);

  RoleDefinition updateRole(RoleDefinition role);

  boolean existsRole(String roleCode);

  boolean roleAllowsPortal(String roleCode, Portal portal);

  Portal findPortalByRole(String roleCode);

  Set<String> findPermissionsByRole(String roleCode);

  void replaceRolePermissions(String roleCode, Set<String> permissionCodes);

  Map<UUID, Set<String>> findEffectiveByAccountId(UUID accountId);

  boolean hasEffectivePermission(UUID accountId, UUID workspaceId, String permissionCode);

  List<UUID> findActiveAccountsWithPermission(UUID workspaceId, String permissionCode);

  List<PermissionOverride> findAccountOverrides(UUID accountId, UUID workspaceId);

  void replaceAccountOverrides(
      UUID accountId, UUID workspaceId, Set<String> grants, Set<String> denies);
}
