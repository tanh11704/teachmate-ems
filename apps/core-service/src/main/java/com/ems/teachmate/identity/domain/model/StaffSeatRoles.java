package com.ems.teachmate.identity.domain.model;

import java.util.Set;

public final class StaffSeatRoles {
  public static final Set<String> ALL = Set.of("ORG_OWNER", "ORG_MANAGER", "TEACHER");

  private StaffSeatRoles() {}
}
