package com.ems.teachmate.audit.application.port.in;

import com.ems.teachmate.audit.application.query.AuditTimelineItem;
import com.ems.teachmate.audit.application.query.AuditTimelinePage;
import com.ems.teachmate.audit.application.query.AuditTimelineQuery;
import java.util.List;

public interface AuditTrailQueryUseCase {
  AuditTimelinePage timeline(AuditTimelineQuery query);

  List<AuditTimelineItem> export(AuditTimelineQuery query);
}
