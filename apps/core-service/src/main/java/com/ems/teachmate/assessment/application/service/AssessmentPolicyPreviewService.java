package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.PreviewAssessmentPolicy;
import com.ems.teachmate.assessment.application.query.PolicyPreview;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public class AssessmentPolicyPreviewService implements PreviewAssessmentPolicy {
  private final AssessmentAuthorization authorization;
  private final Clock clock;

  public AssessmentPolicyPreviewService(
      AssessmentAuthorization authorization, @Qualifier("assessmentClock") Clock clock) {
    this.authorization = authorization;
    this.clock = clock;
  }

  @Override
  public PolicyPreview preview(TenantContext tenant, AssessmentPolicy policy) {
    authorization.requireManage(tenant);
    Instant now = clock.instant();
    try {
      policy.requireStart(now, 0);
      return new PolicyPreview(policy, now, policy.deadline(now), true, null);
    } catch (AssessmentPolicyException exception) {
      return new PolicyPreview(policy, now, null, false, exception.code());
    }
  }
}
