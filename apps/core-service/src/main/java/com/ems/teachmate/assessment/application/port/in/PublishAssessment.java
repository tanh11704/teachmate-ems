package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.application.query.PublicationReadinessView;
import com.ems.teachmate.assessment.domain.model.AssessmentPublication;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface PublishAssessment {
  PublicationReadinessView readiness(TenantContext tenant, UUID assessmentId);

  Result publish(
      TenantContext tenant,
      UUID assessmentId,
      UUID publicationId,
      int expectedPolicyVersion,
      int expectedItemsVersion);

  AssessmentPublication get(TenantContext tenant, UUID assessmentId, UUID publicationId);

  record Result(AssessmentPublication publication, boolean created) {}
}
