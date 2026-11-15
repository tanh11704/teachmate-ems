package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.port.in.ConceptPrerequisiteUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptPrerequisiteStore;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.query.ConceptPrerequisiteChainView;
import com.ems.teachmate.curriculum.application.query.ConceptPrerequisitesView;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.ConceptPrerequisite;
import com.ems.teachmate.curriculum.domain.model.ConceptStatus;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConceptPrerequisiteService implements ConceptPrerequisiteUseCase {
  private static final int MAX_DIRECT_PREREQUISITES = 20;
  private final ConceptStore concepts;
  private final ConceptPrerequisiteStore edges;
  private final CurriculumChangeStore changes;
  private final CurriculumAccess access;
  private final Clock clock;

  public ConceptPrerequisiteService(
      ConceptStore concepts,
      ConceptPrerequisiteStore edges,
      CurriculumChangeStore changes,
      CurriculumAccess access,
      Clock clock) {
    this.concepts = concepts;
    this.edges = edges;
    this.changes = changes;
    this.access = access;
    this.clock = clock;
  }

  @Override
  @Transactional
  public void add(TenantContext tenant, UUID conceptId, UUID prerequisiteId) {
    access.requireAuthor(tenant);
    if (prerequisiteId == null)
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.PREREQUISITE_REQUIRED, "/prerequisiteId");
    access.activeSubjectOfConcept(tenant, conceptId);
    Concept concept = find(tenant, conceptId);
    Concept prerequisite = find(tenant, prerequisiteId);
    if (conceptId.equals(prerequisiteId))
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.PREREQUISITE_SELF, "/prerequisiteId");
    if (!concept.subjectId().equals(prerequisite.subjectId()))
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.PREREQUISITE_OTHER_SUBJECT, "/prerequisiteId");
    if (concept.status() == ConceptStatus.ARCHIVED
        || prerequisite.status() == ConceptStatus.ARCHIVED)
      throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_CONCEPT_ARCHIVED);
    if (edges.exists(tenant, concept.subjectId(), prerequisiteId, conceptId))
      throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_DUPLICATE);
    if (edges.countPrerequisites(tenant, concept.subjectId(), conceptId)
        >= MAX_DIRECT_PREREQUISITES)
      throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_LIMIT);
    if (edges.leadsTo(tenant, concept.subjectId(), conceptId, prerequisiteId))
      throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_CYCLE);
    Instant now = clock.instant();
    edges.add(
        tenant,
        new ConceptPrerequisite(
            tenant.tenantId(),
            concept.subjectId(),
            prerequisiteId,
            conceptId,
            tenant.accountId(),
            now));
    changes.append(
        tenant,
        List.of(
            CurriculumChange.prerequisiteAdded(concept, prerequisite, tenant.accountId(), now)));
  }

  @Override
  @Transactional
  public void remove(TenantContext tenant, UUID conceptId, UUID prerequisiteId) {
    access.requireAuthor(tenant);
    access.activeSubjectOfConcept(tenant, conceptId);
    Concept concept = find(tenant, conceptId);
    if (!edges.exists(tenant, concept.subjectId(), prerequisiteId, conceptId))
      throw new CurriculumNotFoundException();
    Concept prerequisite = find(tenant, prerequisiteId);
    edges.remove(tenant, concept.subjectId(), prerequisiteId, conceptId);
    changes.append(
        tenant,
        List.of(
            CurriculumChange.prerequisiteRemoved(
                concept, prerequisite, tenant.accountId(), clock.instant())));
  }

  @Override
  @Transactional(readOnly = true)
  public ConceptPrerequisitesView direct(TenantContext tenant, UUID conceptId) {
    Concept concept = find(tenant, conceptId);
    return new ConceptPrerequisitesView(
        edges.chain(tenant, concept.subjectId(), conceptId, true, 1).stream()
            .map(ConceptPrerequisiteChainView.Item::concept)
            .toList(),
        edges.chain(tenant, concept.subjectId(), conceptId, false, 1).stream()
            .map(ConceptPrerequisiteChainView.Item::concept)
            .toList());
  }

  @Override
  @Transactional(readOnly = true)
  public ConceptPrerequisiteChainView chain(
      TenantContext tenant, UUID conceptId, String direction, String depth) {
    if (!"UPSTREAM".equals(direction) && !"DOWNSTREAM".equals(direction))
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.PREREQUISITE_CHAIN_INVALID, "/direction");
    int maxDepth;
    try {
      maxDepth = depth == null ? 1 : Integer.parseInt(depth);
    } catch (NumberFormatException exception) {
      maxDepth = 0;
    }
    if (maxDepth < 1 || maxDepth > 10)
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.PREREQUISITE_CHAIN_INVALID, "/depth");
    Concept concept = find(tenant, conceptId);
    return new ConceptPrerequisiteChainView(
        edges.chain(
            tenant, concept.subjectId(), conceptId, "UPSTREAM".equals(direction), maxDepth));
  }

  private Concept find(TenantContext tenant, UUID id) {
    return concepts.findById(tenant, id).orElseThrow(CurriculumNotFoundException::new);
  }
}
