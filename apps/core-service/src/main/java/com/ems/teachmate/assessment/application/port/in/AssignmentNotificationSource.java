package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Trusted event consumer boundary. Returns only the immutable assignment recipient snapshot. */
public interface AssignmentNotificationSource {
  record Snapshot(UUID assignmentId, Instant assignedAt, List<UUID> studentIds) {}

  Snapshot load(TenantContext producer, UUID assessmentId, UUID assignmentId);
}
