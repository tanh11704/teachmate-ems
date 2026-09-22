package com.ems.teachmate.identity.domain.model;

public record PermissionOverride(String permissionCode, Effect effect) {
  public enum Effect {
    GRANT,
    DENY
  }
}
