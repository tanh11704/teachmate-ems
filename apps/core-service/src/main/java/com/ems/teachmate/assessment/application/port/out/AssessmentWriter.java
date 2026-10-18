package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.domain.model.Assessment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Optional;
import java.util.UUID;

public interface AssessmentWriter {
  Optional<Assessment> findForUpdate(TenantContext tenant, UUID id);

  boolean createIfAbsent(TenantContext tenant, Assessment assessment);

  void update(TenantContext tenant, int previousVersion, Assessment assessment);
}
