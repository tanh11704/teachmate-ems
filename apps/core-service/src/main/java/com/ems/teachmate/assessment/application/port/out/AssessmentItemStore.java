package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.domain.model.AssessmentComposition;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;

public interface AssessmentItemStore {
  Optional<AssessmentComposition> find(TenantContext tenant, UUID assessmentId);

  Optional<AssessmentComposition> findForUpdate(TenantContext tenant, UUID assessmentId);

  void replace(
      TenantContext tenant,
      int previousItemsVersion,
      AssessmentComposition next,
      UUID actor,
      Instant now);
}
