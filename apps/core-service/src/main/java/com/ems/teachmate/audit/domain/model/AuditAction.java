package com.ems.teachmate.audit.domain.model;

import com.ems.teachmate.audit.domain.exception.InvalidAuditEntryException;

public record AuditAction(String value) {
  public AuditAction {
    if (value == null || !value.matches("^[A-Z][A-Z0-9_]{2,63}$")) {
      throw new InvalidAuditEntryException("action");
    }
  }
}
