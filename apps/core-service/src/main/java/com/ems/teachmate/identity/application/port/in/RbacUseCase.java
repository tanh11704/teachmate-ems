package com.ems.teachmate.identity.application.port.in;

import com.ems.teachmate.identity.application.query.AccessControlChangeCursor;
import com.ems.teachmate.identity.application.query.AccessControlChangeViewPage;
import com.ems.teachmate.identity.domain.model.AdminAccountTarget;
import com.ems.teachmate.identity.domain.model.PermissionDefinition;
import com.ems.teachmate.identity.domain.model.PermissionOverride;
import com.ems.teachmate.identity.domain.model.Portal;
import com.ems.teachmate.identity.domain.model.RoleDefinition;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface RbacUseCase {
  AccessControlChangeViewPage listAuditEvents(
      UUID targetAccountId, String roleCode, int limit, AccessControlChangeCursor cursor);

  List<PermissionDefinition> listPermissions();

  List<RoleDefinition> listRoles();

  List<AdminAccountTarget> searchAccounts(String email);

  RoleDefinition createRole(
      UUID actorAccountId,
      String code,
      String name,
      String description,
      Portal portal,
      Set<String> permissions);

  RoleDefinition updateRole(
      UUID actorAccountId, String code, String name, String description, Portal portal);

  Set<String> getRolePermissions(String roleCode);

  Set<String> replaceRolePermissions(
      UUID actorAccountId, String roleCode, Set<String> permissionCodes);

  List<PermissionOverride> getAccountOverrides(UUID accountId, UUID workspaceId);

  List<PermissionOverride> replaceAccountOverrides(
      UUID actorAccountId,
      UUID accountId,
      UUID workspaceId,
      Set<String> grants,
      Set<String> denies);
}
