package com.ems.teachmate.audit.application.port.in;

import com.ems.teachmate.audit.application.query.AuditTimelinePage;
import com.ems.teachmate.audit.application.query.AuditTimelineQuery;

public interface AuditTrailQueryUseCase {
  AuditTimelinePage timeline(AuditTimelineQuery query);
}
