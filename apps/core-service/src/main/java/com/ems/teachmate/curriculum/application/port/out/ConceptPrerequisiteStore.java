package com.ems.teachmate.curriculum.application.port.out;

import com.ems.teachmate.curriculum.application.query.ConceptPrerequisiteChainView;
import com.ems.teachmate.curriculum.domain.model.ConceptPrerequisite;
import com.ems.teachmate.curriculum.domain.model.TaxonomyPrerequisite;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface ConceptPrerequisiteStore {
  List<ConceptPrerequisiteChainView.Item> chain(
      TenantContext tenant, UUID subjectId, UUID conceptId, boolean upstream, int maxDepth);

  List<TaxonomyPrerequisite> findBySubject(TenantContext tenant, UUID subjectId);

  boolean exists(TenantContext tenant, UUID subjectId, UUID prerequisiteId, UUID conceptId);

  int countPrerequisites(TenantContext tenant, UUID subjectId, UUID conceptId);

  boolean leadsTo(TenantContext tenant, UUID subjectId, UUID fromId, UUID toId);

  void add(TenantContext tenant, ConceptPrerequisite prerequisite);

  void remove(TenantContext tenant, UUID subjectId, UUID prerequisiteId, UUID conceptId);
}
