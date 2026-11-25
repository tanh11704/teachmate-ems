package com.ems.teachmate.audit.application.port.out;

import com.ems.teachmate.audit.domain.model.AuditEntry;

public interface AuditEntryStore {
  void append(AuditEntry entry);
}
