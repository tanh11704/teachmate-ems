package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface AssignmentResultsAccess {
  ResultScope requireRead(TenantContext tenant, UUID assessmentId, UUID assignmentId);

  ResultScope requireRelease(TenantContext tenant, UUID assessmentId, UUID assignmentId);

  record ResultScope(
      UUID workspaceId,
      UUID assignmentId,
      UUID assessmentId,
      UUID publicationId,
      UUID classroomId,
      PolicySnapshot policySnapshot) {}
}
