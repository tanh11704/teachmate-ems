package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.domain.model.AssessmentPublication;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

public interface AssessmentPublicationStore {
  void lockId(UUID id);

  Optional<AssessmentPublication> find(TenantContext tenant, UUID id);

  Optional<AssessmentPublication> find(UUID workspaceId, UUID id);

  boolean lockAssessmentForStart(UUID workspaceId, UUID assessmentId);

  Optional<AssessmentPublication> findByVersions(
      TenantContext tenant, UUID assessmentId, int policyVersion, int itemsVersion);

  Optional<AssessmentPublication> latest(TenantContext tenant, UUID assessmentId);

  boolean existsElsewhere(UUID id, UUID workspaceId);

  void save(TenantContext tenant, AssessmentPublication publication);

  void markPublished(TenantContext tenant, UUID assessmentId);
}
