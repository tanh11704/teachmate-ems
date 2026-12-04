package com.ems.teachmate.audit.presentation.controller;

import com.ems.teachmate.audit.application.query.AuditTimelineItem;
import com.ems.teachmate.audit.application.query.AuditTrailRecord;
import com.ems.teachmate.events.application.port.out.DomainEventTrace;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import org.springframework.stereotype.Component;

@Component
public class AuditTrailCsvWriter {
  private static final String HEADER =
      "occurredAt,kind,source,action,actorId,tenantId,targetType,targetId,correlationId,deliveryStatus";

  public byte[] write(List<AuditTimelineItem> items) {
    StringBuilder csv = new StringBuilder(HEADER).append("\r\n");
    for (AuditTimelineItem item : items) {
      String row =
          switch (item) {
            case AuditTimelineItem.Change change -> {
              AuditTrailRecord r = change.record();
              yield row(
                  r.occurredAt(),
                  "ACTION",
                  r.source(),
                  r.action(),
                  r.actorId(),
                  r.tenantId(),
                  r.targetType(),
                  r.targetId(),
                  r.correlationId(),
                  null);
            }
            case AuditTimelineItem.Event event -> {
              DomainEventTrace r = event.trace();
              yield row(
                  r.createdAt(),
                  "EVENT",
                  null,
                  r.eventType(),
                  null,
                  r.tenantId(),
                  null,
                  r.aggregateId(),
                  r.correlationId(),
                  r.status());
            }
          };
      csv.append(row).append("\r\n");
    }
    return csv.toString().getBytes(StandardCharsets.UTF_8);
  }

  private String row(Object... values) {
    StringJoiner row = new StringJoiner(",");
    for (Object value : values) row.add(escape(Objects.toString(value, "")));
    return row.toString();
  }

  private String escape(String value) {
    if (!value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0) value = "'" + value;
    if (value.indexOf(',') >= 0
        || value.indexOf('"') >= 0
        || value.indexOf('\r') >= 0
        || value.indexOf('\n') >= 0) {
      return "\"" + value.replace("\"", "\"\"") + "\"";
    }
    return value;
  }
}
