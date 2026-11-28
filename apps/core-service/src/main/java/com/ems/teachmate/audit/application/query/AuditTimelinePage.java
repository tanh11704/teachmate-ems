package com.ems.teachmate.audit.application.query;

import java.util.List;

public record AuditTimelinePage(List<AuditTimelineItem> items, AuditTimelineCursor next) {
  public AuditTimelinePage {
    items = List.copyOf(items);
  }
}
