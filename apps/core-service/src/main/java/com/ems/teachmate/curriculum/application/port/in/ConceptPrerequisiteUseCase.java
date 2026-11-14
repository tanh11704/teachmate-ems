package com.ems.teachmate.curriculum.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface ConceptPrerequisiteUseCase {
  void add(TenantContext tenant, UUID conceptId, UUID prerequisiteId);

  void remove(TenantContext tenant, UUID conceptId, UUID prerequisiteId);
}
