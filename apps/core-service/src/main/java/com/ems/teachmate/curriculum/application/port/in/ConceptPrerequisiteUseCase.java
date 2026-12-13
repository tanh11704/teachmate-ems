package com.ems.teachmate.curriculum.application.port.in;

import com.ems.teachmate.curriculum.application.query.ConceptPrerequisiteChainView;
import com.ems.teachmate.curriculum.application.query.ConceptPrerequisitesView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface ConceptPrerequisiteUseCase {
  ConceptPrerequisitesView direct(TenantContext tenant, UUID conceptId);

  ConceptPrerequisiteChainView chain(
      TenantContext tenant, UUID conceptId, String direction, String depth);

  void add(TenantContext tenant, UUID conceptId, UUID prerequisiteId, String source);

  void remove(TenantContext tenant, UUID conceptId, UUID prerequisiteId);
}
