package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.application.query.PolicyPreview;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.tenancy.domain.TenantContext;

public interface PreviewAssessmentPolicy {
  PolicyPreview preview(TenantContext tenant, AssessmentPolicy policy);
}
