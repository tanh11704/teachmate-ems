package com.ems.teachmate.consent.application.service;

import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ConsentAudit {
  private final AuditTrailRecorder audit;

  void record(
      TenantContext actor,
      String action,
      String type,
      UUID id,
      Map<String, Object> details,
      Instant now) {
    audit.record(
        new RecordAuditCommand(
            AuditSource.ACCESS_CONTROL,
            action,
            actor.accountId(),
            actor.tenantId(),
            type,
            id.toString(),
            null,
            Map.of(),
            details,
            now));
  }
}
