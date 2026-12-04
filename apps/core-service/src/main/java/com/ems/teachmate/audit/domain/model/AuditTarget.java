package com.ems.teachmate.audit.domain.model;

import com.ems.teachmate.audit.domain.exception.InvalidAuditEntryException;
import java.util.UUID;

public record AuditTarget(String type, String id) {
  public AuditTarget {
    if (type == null || !type.matches("^[A-Z][A-Z_]{2,39}$")) {
      throw new InvalidAuditEntryException("target.type");
    }
    if (id == null
        || id.isEmpty()
        || id.length() > 64
        || id.codePoints().anyMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))) {
      throw new InvalidAuditEntryException("target.id");
    }
  }

  public static AuditTarget of(String type, UUID id) {
    if (id == null) throw new InvalidAuditEntryException("target.id");
    return new AuditTarget(type, id.toString());
  }
}
