package com.ems.teachmate.identity.domain.model;

import java.util.Set;

public enum Portal {
  EDUCATOR(Set.of(Role.TEACHER, Role.ORG_MANAGER, Role.REVIEWER)),
  STUDENT(Set.of(Role.STUDENT)),
  PARENT(Set.of(Role.PARENT)),
  ADMIN(Set.of(Role.SYSTEM_ADMIN));

  private final Set<Role> allowedRoles;

  Portal(Set<Role> allowedRoles) {
    this.allowedRoles = allowedRoles;
  }

  public boolean allows(Role role) {
    return allowedRoles.contains(role);
  }
}
