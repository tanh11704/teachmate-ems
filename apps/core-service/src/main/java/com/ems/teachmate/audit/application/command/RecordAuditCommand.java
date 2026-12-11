package com.ems.teachmate.audit.application.command;

import com.ems.teachmate.audit.domain.model.AuditSource;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record RecordAuditCommand(
    AuditSource source,
    String action,
    UUID actorId,
    UUID tenantId,
    String targetType,
    String targetId,
    String reason,
    Map<String, Object> previous,
    Map<String, Object> next,
    Instant occurredAt) {}
