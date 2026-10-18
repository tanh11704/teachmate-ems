package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.domain.model.Assessment;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssessmentReader {
  List<Assessment> findAll(TenantContext tenant);

  Optional<Assessment> find(TenantContext tenant, UUID id);

  Optional<PolicySnapshot> snapshot(TenantContext tenant, UUID id, int version);
}
