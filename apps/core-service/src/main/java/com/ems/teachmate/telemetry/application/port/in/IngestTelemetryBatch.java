package com.ems.teachmate.telemetry.application.port.in;

import com.ems.teachmate.telemetry.domain.model.RejectionCode;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface IngestTelemetryBatch {
  Receipt ingest(TenantContext tenant, List<RawEvent> events, Instant receivedAt);

  record RawEvent(Object value) {}

  record Receipt(int accepted, int duplicates, int rejected, List<Rejection> rejections) {
    public Receipt {
      rejections = List.copyOf(rejections);
    }
  }

  record Rejection(int index, UUID eventId, RejectionCode code) {}
}
