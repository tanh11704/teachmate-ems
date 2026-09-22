package com.ems.teachmate.identity.domain.model;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public record AdminAccountTarget(
    UUID id, String email, AccountStatus status, List<Workspace> workspaces) {
  public record Workspace(
      UUID id,
      String name,
      Set<String> roles,
      Set<String> inheritedPermissions,
      Set<String> effectivePermissions) {}
}
