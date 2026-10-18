package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.application.query.AssessmentCursor;
import com.ems.teachmate.assessment.application.query.AssessmentPage;
import com.ems.teachmate.assessment.domain.model.Assessment;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface AssessmentQueries {
  AssessmentPage list(TenantContext tenant, int limit, AssessmentCursor after);

  Assessment get(TenantContext tenant, UUID id);

  PolicySnapshot snapshot(TenantContext tenant, UUID id, int version);
}
