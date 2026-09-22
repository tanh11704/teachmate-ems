package com.ems.teachmate.identity.application.port.in;

import com.ems.teachmate.identity.domain.model.AdminAccountTarget;
import com.ems.teachmate.identity.domain.model.PermissionDefinition;
import com.ems.teachmate.identity.domain.model.PermissionOverride;
import com.ems.teachmate.identity.domain.model.Portal;
import com.ems.teachmate.identity.domain.model.RoleDefinition;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface RbacUseCase {
  List<PermissionDefinition> listPermissions();

  List<RoleDefinition> listRoles();

  List<AdminAccountTarget> searchAccounts(String email);

  RoleDefinition createRole(
      String code, String name, String description, Portal portal, Set<String> permissions);

  RoleDefinition updateRole(String code, String name, String description, Portal portal);

  Set<String> getRolePermissions(String roleCode);

  Set<String> replaceRolePermissions(String roleCode, Set<String> permissionCodes);

  List<PermissionOverride> getAccountOverrides(UUID accountId, UUID workspaceId);

  List<PermissionOverride> replaceAccountOverrides(
      UUID accountId, UUID workspaceId, Set<String> grants, Set<String> denies);
}
