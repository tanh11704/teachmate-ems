package com.ems.teachmate.identity.domain.model;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

public record AccessControlSnapshot(
    String name,
    String description,
    Portal portal,
    Set<String> permissions,
    Set<String> grants,
    Set<String> denies) {
  public AccessControlSnapshot {
    permissions = sorted(permissions);
    grants = sorted(grants);
    denies = sorted(denies);
  }

  private static Set<String> sorted(Set<String> values) {
    return values == null ? null : Collections.unmodifiableSortedSet(new TreeSet<>(values));
  }
}
