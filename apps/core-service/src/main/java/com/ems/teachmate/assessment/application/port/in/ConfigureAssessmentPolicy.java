package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.domain.model.Assessment;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.assessment.domain.model.PolicyWarning;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface ConfigureAssessmentPolicy {
  Result configure(
      TenantContext tenant,
      UUID id,
      String title,
      AssessmentType type,
      int expectedVersion,
      AssessmentPolicy policy);

  record Result(Assessment assessment, Outcome outcome, List<PolicyWarning> warnings) {}

  enum Outcome {
    CREATED,
    REVISED,
    UNCHANGED
  }
}
