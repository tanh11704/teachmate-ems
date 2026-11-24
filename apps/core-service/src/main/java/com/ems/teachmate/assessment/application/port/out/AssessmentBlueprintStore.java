package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.assessment.domain.model.AssessmentBlueprint;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;

public interface AssessmentBlueprintStore {
  Optional<AssessmentBlueprint> find(TenantContext tenant, UUID assessmentId);

  Optional<AssessmentBlueprint> findForUpdate(TenantContext tenant, UUID assessmentId);

  void append(
      TenantContext tenant, int previousVersion, AssessmentBlueprint next, UUID actor, Instant now);
}
