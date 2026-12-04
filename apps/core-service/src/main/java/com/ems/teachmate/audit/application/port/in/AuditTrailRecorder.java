package com.ems.teachmate.audit.application.port.in;

import com.ems.teachmate.audit.application.command.RecordAuditCommand;

public interface AuditTrailRecorder {
  void record(RecordAuditCommand command);
}
