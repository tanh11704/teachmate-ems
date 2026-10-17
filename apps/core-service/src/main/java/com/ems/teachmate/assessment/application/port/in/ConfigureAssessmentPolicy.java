package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.domain.model.Assessment;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface ConfigureAssessmentPolicy {
  Assessment configure(
      TenantContext tenant, UUID id, String title, int expectedVersion, AssessmentPolicy policy);
}
