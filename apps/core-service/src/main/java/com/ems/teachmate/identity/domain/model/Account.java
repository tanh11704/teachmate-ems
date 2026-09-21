package com.ems.teachmate.identity.domain.model;

import java.util.UUID;

public record Account(
    UUID id, String email, String passwordHash, Workspace workspace, String googleSubject) {
  @Override
  public String toString() {
    return "Account[id="
        + id
        + ", email="
        + email
        + ", passwordHash=<redacted>, workspace="
        + workspace
        + "]";
  }
}
