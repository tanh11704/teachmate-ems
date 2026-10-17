package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.domain.model.Assessment;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface AssessmentQueries {
  List<Assessment> list(TenantContext tenant);

  Assessment get(TenantContext tenant, UUID id);

  PolicySnapshot snapshot(TenantContext tenant, UUID id, int version);
}
