package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.in.RbacUseCase;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.exception.InvalidPermissionAssignmentException;
import com.ems.teachmate.identity.domain.model.AdminAccountTarget;
import com.ems.teachmate.identity.domain.model.PermissionDefinition;
import com.ems.teachmate.identity.domain.model.PermissionOverride;
import com.ems.teachmate.identity.domain.model.Portal;
import com.ems.teachmate.identity.domain.model.RoleDefinition;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RbacService implements RbacUseCase {
  private static final String SYSTEM_MANAGE = "SYSTEM_MANAGE";
  private final RbacStore rbac;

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
      String code, String name, String description, Portal portal, Set<String> permissionCodes) {
    String normalized = code.trim().toUpperCase(java.util.Locale.ROOT);
    RoleDefinition created =
        rbac.createRole(
            new RoleDefinition(normalized, name.trim(), description.trim(), portal, false));
    rbac.replaceRolePermissions(normalized, Set.copyOf(permissionCodes));
    return created;
  }

  @Override
  @Transactional
  public RoleDefinition updateRole(String code, String name, String description, Portal portal) {
    RoleDefinition current =
        rbac.findAllRoles().stream()
            .filter(role -> role.code().equals(code))
            .findFirst()
            .orElseThrow(
                () -> new InvalidPermissionAssignmentException("Role không tồn tại: " + code));
    return rbac.updateRole(
        new RoleDefinition(code, name.trim(), description.trim(), portal, current.systemRole()));
  }

  @Override
  @Transactional(readOnly = true)
  public Set<String> getRolePermissions(String roleCode) {
    requireRole(roleCode);
    return rbac.findPermissionsByRole(roleCode);
  }

  @Override
  @Transactional
  public Set<String> replaceRolePermissions(String roleCode, Set<String> permissionCodes) {
    requireRole(roleCode);
    if (roleCode.equals("SYSTEM_ADMIN") && !permissionCodes.contains(SYSTEM_MANAGE))
      throw new InvalidPermissionAssignmentException(
          "SYSTEM_ADMIN luôn phải giữ quyền SYSTEM_MANAGE để tránh khóa quản trị hệ thống.");
    if (!roleCode.equals("SYSTEM_ADMIN") && permissionCodes.contains(SYSTEM_MANAGE))
      throw new InvalidPermissionAssignmentException(
          "SYSTEM_MANAGE chỉ có thể được gán cho role SYSTEM_ADMIN.");
    rbac.replaceRolePermissions(roleCode, Set.copyOf(permissionCodes));
    return rbac.findPermissionsByRole(roleCode);
  }

  @Override
  @Transactional(readOnly = true)
  public List<PermissionOverride> getAccountOverrides(UUID accountId, UUID workspaceId) {
    return rbac.findAccountOverrides(accountId, workspaceId);
  }

  @Override
  @Transactional
  public List<PermissionOverride> replaceAccountOverrides(
      UUID accountId, UUID workspaceId, Set<String> grants, Set<String> denies) {
    if (grants.contains(SYSTEM_MANAGE) || denies.contains(SYSTEM_MANAGE))
      throw new InvalidPermissionAssignmentException(
          "SYSTEM_MANAGE không hỗ trợ override theo account hoặc workspace.");
    rbac.replaceAccountOverrides(accountId, workspaceId, Set.copyOf(grants), Set.copyOf(denies));
    return rbac.findAccountOverrides(accountId, workspaceId);
  }

  private void requireRole(String roleCode) {
    if (!rbac.existsRole(roleCode))
      throw new InvalidPermissionAssignmentException("Role không tồn tại: " + roleCode);
  }
}
