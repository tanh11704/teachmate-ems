package com.ems.teachmate.curriculum.application.port.out;

import com.ems.teachmate.curriculum.application.query.ConceptPrerequisiteChainView;
import com.ems.teachmate.curriculum.domain.model.ConceptPrerequisite;
import com.ems.teachmate.curriculum.domain.model.PlatformConceptPrerequisite;
import com.ems.teachmate.curriculum.domain.model.TaxonomyPrerequisite;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface ConceptPrerequisiteStore {
  void lockGraph(TenantContext tenant);

  List<ConceptPrerequisiteChainView.Item> chain(
      TenantContext tenant, UUID conceptId, boolean upstream, int maxDepth);

  List<TaxonomyPrerequisite> findSameSubjectEdges(TenantContext tenant, UUID subjectId);

  boolean exists(TenantContext tenant, UUID prerequisiteId, UUID conceptId);

  boolean platformExists(TenantContext tenant, UUID platformConceptId, UUID conceptId);

  int countPrerequisites(TenantContext tenant, UUID conceptId);

  boolean leadsTo(TenantContext tenant, UUID fromId, UUID toId);

  void add(TenantContext tenant, ConceptPrerequisite prerequisite);

  void addPlatform(TenantContext tenant, PlatformConceptPrerequisite prerequisite);

  void remove(TenantContext tenant, UUID prerequisiteId, UUID conceptId);

  void removePlatform(TenantContext tenant, UUID platformConceptId, UUID conceptId);
}
