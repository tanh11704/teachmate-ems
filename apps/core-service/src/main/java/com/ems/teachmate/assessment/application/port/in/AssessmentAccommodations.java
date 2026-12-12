package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.domain.model.AssessmentAccommodationRevision;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Optional;
import java.util.UUID;

public interface AssessmentAccommodations {
  Optional<AssessmentAccommodationRevision> get(
      TenantContext tenant, UUID assessmentId, UUID assignmentId, UUID studentId);

  AssessmentAccommodationRevision configure(
      TenantContext tenant,
      UUID assessmentId,
      UUID assignmentId,
      UUID studentId,
      int extraTimeSeconds,
      String reason);
}
