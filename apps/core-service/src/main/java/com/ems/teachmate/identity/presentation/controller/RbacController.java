package com.ems.teachmate.identity.presentation.controller;

import com.ems.teachmate.identity.application.port.in.RbacUseCase;
import com.ems.teachmate.identity.domain.model.AdminAccountTarget;
import com.ems.teachmate.identity.domain.model.PermissionDefinition;
import com.ems.teachmate.identity.domain.model.PermissionOverride;
import com.ems.teachmate.identity.domain.model.Portal;
import com.ems.teachmate.identity.domain.model.RoleDefinition;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/rbac")
@PreAuthorize("hasAuthority('PERMISSION_SYSTEM_MANAGE')")
@RequiredArgsConstructor
public class RbacController {
  private final RbacUseCase rbac;

  @GetMapping("/permissions")
  List<PermissionDefinition> permissions() {
    return rbac.listPermissions();
  }

  @GetMapping("/roles")
  List<RoleDefinition> roles() {
    return rbac.listRoles();
  }

  @GetMapping("/accounts")
  List<AdminAccountTarget> accounts(
      @RequestParam @jakarta.validation.constraints.Size(min = 3, max = 254) String email) {
    return rbac.searchAccounts(email);
  }

  @PostMapping("/roles")
  RoleDefinition createRole(@Valid @RequestBody CreateRoleRequest request) {
    return rbac.createRole(
        request.code(),
        request.name(),
        request.description(),
        request.portal(),
        request.permissions());
  }

  @PutMapping("/roles/{roleCode}")
  RoleDefinition updateRole(
      @PathVariable String roleCode, @Valid @RequestBody UpdateRoleRequest request) {
    return rbac.updateRole(roleCode, request.name(), request.description(), request.portal());
  }

  @GetMapping("/roles/{roleCode}/permissions")
  PermissionCodes rolePermissions(@PathVariable String roleCode) {
    return new PermissionCodes(rbac.getRolePermissions(roleCode));
  }

  @PutMapping("/roles/{roleCode}/permissions")
  PermissionCodes replaceRolePermissions(
      @PathVariable String roleCode, @Valid @RequestBody PermissionCodes request) {
    return new PermissionCodes(rbac.replaceRolePermissions(roleCode, request.permissions()));
  }

  @GetMapping("/accounts/{accountId}/workspaces/{workspaceId}/overrides")
  List<PermissionOverride> accountOverrides(
      @PathVariable UUID accountId, @PathVariable UUID workspaceId) {
    return rbac.getAccountOverrides(accountId, workspaceId);
  }

  @PutMapping("/accounts/{accountId}/workspaces/{workspaceId}/overrides")
  List<PermissionOverride> replaceAccountOverrides(
      @PathVariable UUID accountId,
      @PathVariable UUID workspaceId,
      @Valid @RequestBody AccountOverrides request) {
    return rbac.replaceAccountOverrides(accountId, workspaceId, request.grants(), request.denies());
  }

  record PermissionCodes(
      @NotNull Set<@Pattern(regexp = "[A-Z][A-Z0-9_]{1,79}") String> permissions) {}

  record CreateRoleRequest(
      @NotNull @Pattern(regexp = "[A-Z][A-Z0-9_]{1,31}") String code,
      @NotNull @jakarta.validation.constraints.Size(min = 2, max = 120) String name,
      @NotNull @jakarta.validation.constraints.Size(max = 500) String description,
      @NotNull Portal portal,
      @NotNull Set<@Pattern(regexp = "[A-Z][A-Z0-9_]{1,79}") String> permissions) {}

  record UpdateRoleRequest(
      @NotNull @jakarta.validation.constraints.Size(min = 2, max = 120) String name,
      @NotNull @jakarta.validation.constraints.Size(max = 500) String description,
      @NotNull Portal portal) {}

  record AccountOverrides(
      @NotNull Set<@Pattern(regexp = "[A-Z][A-Z0-9_]{1,79}") String> grants,
      @NotNull Set<@Pattern(regexp = "[A-Z][A-Z0-9_]{1,79}") String> denies) {}
}
