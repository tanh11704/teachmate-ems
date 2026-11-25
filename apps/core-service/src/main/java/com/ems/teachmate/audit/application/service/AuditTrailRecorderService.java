package com.ems.teachmate.audit.application.service;

import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.application.port.out.CurrentCorrelation;
import com.ems.teachmate.audit.domain.model.AuditAction;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.domain.model.AuditTarget;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditTrailRecorderService implements AuditTrailRecorder {
  private final AuditEntryStore store;
  private final CurrentCorrelation correlation;

  public AuditTrailRecorderService(AuditEntryStore store, CurrentCorrelation correlation) {
    this.store = store;
    this.correlation = correlation;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void record(RecordAuditCommand command) {
    if (command == null) throw new IllegalArgumentException("Lệnh ghi audit không được null.");
    AuditEntry entry =
        new AuditEntry(
            UUID.randomUUID(),
            command.occurredAt(),
            command.source(),
            new AuditAction(command.action()),
            command.actorId(),
            command.tenantId(),
            new AuditTarget(command.targetType(), command.targetId()),
            correlation.correlationId(),
            command.reason(),
            command.previous(),
            command.next());
    store.append(entry);
  }
}
