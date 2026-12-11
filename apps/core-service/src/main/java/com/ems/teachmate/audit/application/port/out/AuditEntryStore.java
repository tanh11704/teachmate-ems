package com.ems.teachmate.audit.application.port.out;

import com.ems.teachmate.audit.application.query.AuditTimelineCursor;
import com.ems.teachmate.audit.application.query.AuditTrailFilter;
import com.ems.teachmate.audit.application.query.AuditTrailRecord;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import java.util.List;

public interface AuditEntryStore {
  void append(AuditEntry entry);

  List<AuditTrailRecord> find(AuditTrailFilter filter, AuditTimelineCursor cursor, int limit);
}
