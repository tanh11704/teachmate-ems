package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.port.in.ConceptPrerequisiteUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptPrerequisiteStore;
import com.ems.teachmate.curriculum.application.port.out.ConceptReferenceStore;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.query.ConceptPrerequisiteChainView;
import com.ems.teachmate.curriculum.application.query.ConceptPrerequisitesView;
import com.ems.teachmate.curriculum.application.query.ConceptReference;
import com.ems.teachmate.curriculum.application.query.ConceptReferenceSource;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.ConceptPrerequisite;
import com.ems.teachmate.curriculum.domain.model.ConceptStatus;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.PlatformConceptPrerequisite;
import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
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
  private final ConceptReferenceStore references;
  private final CurriculumChangeStore changes;
  private final CurriculumAccess access;
  private final Clock clock;

  public ConceptPrerequisiteService(
      ConceptStore concepts,
      ConceptPrerequisiteStore edges,
      ConceptReferenceStore references,
      CurriculumChangeStore changes,
      CurriculumAccess access,
      Clock clock) {
    this.concepts = concepts;
    this.edges = edges;
    this.references = references;
    this.changes = changes;
    this.access = access;
    this.clock = clock;
  }

  @Override
  @Transactional
  public void add(TenantContext tenant, UUID conceptId, UUID prerequisiteId, String source) {
    access.requireAuthor(tenant);
    if (prerequisiteId == null)
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.PREREQUISITE_REQUIRED, "/prerequisiteId");
    boolean platform = ConceptReferenceSource.PLATFORM.name().equals(source);
    boolean workspace = source == null || ConceptReferenceSource.WORKSPACE.name().equals(source);
    if ((!workspace && !platform) || (platform && PlatformWorkspace.ID.equals(tenant.tenantId())))
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.PREREQUISITE_SOURCE_INVALID, "/source");
    if (!platform && conceptId.equals(prerequisiteId))
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.PREREQUISITE_SELF, "/prerequisiteId");
    edges.lockGraph(tenant);
    access.activeSubjectOfConcept(tenant, conceptId);
    Concept concept = find(tenant, conceptId);
    if (platform) {
      addPlatform(tenant, concept, prerequisiteId);
      return;
    }

    // Lock before loading A: a concurrent archive may finish while this writer waits.
    // Re-locking B's subject for a same-subject edge is harmless and avoids a stale JPA snapshot.
    Subject prerequisiteSubject = access.subjectOfConceptForUpdate(tenant, prerequisiteId);
    if (prerequisiteSubject.status() == SubjectStatus.ARCHIVED)
      throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_SUBJECT_ARCHIVED);
    Concept prerequisite = find(tenant, prerequisiteId);
    if (concept.status() == ConceptStatus.ARCHIVED
        || prerequisite.status() == ConceptStatus.ARCHIVED)
      throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_CONCEPT_ARCHIVED);
    if (edges.exists(tenant, prerequisiteId, conceptId))
      throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_DUPLICATE);
    requireCapacity(tenant, conceptId);
    if (edges.leadsTo(tenant, conceptId, prerequisiteId))
      throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_CYCLE);
    Instant now = clock.instant();
    edges.add(
        tenant,
        new ConceptPrerequisite(
            tenant.tenantId(),
            concept.subjectId(),
            prerequisite.subjectId(),
            prerequisiteId,
            conceptId,
            tenant.accountId(),
            now));
    changes.append(
        tenant,
        List.of(
            CurriculumChange.prerequisiteAdded(concept, prerequisite, tenant.accountId(), now)));
  }

  private void addPlatform(TenantContext tenant, Concept concept, UUID prerequisiteId) {
    if (concept.status() == ConceptStatus.ARCHIVED)
      throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_CONCEPT_ARCHIVED);
    List<UUID> ids = List.of(prerequisiteId);
    List<ConceptReference> selectable = references.selectablePlatformRelease(ids);
    if (selectable.isEmpty()) {
      if (!references.platformReleaseLabels(ids).isEmpty())
        throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_CONCEPT_ARCHIVED);
      throw new CurriculumNotFoundException();
    }
    if (edges.platformExists(tenant, prerequisiteId, concept.id()))
      throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_DUPLICATE);
    requireCapacity(tenant, concept.id());
    // Platform concepts cannot depend on workspace concepts, so this edge cannot close a cycle.
    Instant now = clock.instant();
    edges.addPlatform(
        tenant,
        new PlatformConceptPrerequisite(
            tenant.tenantId(),
            concept.subjectId(),
            prerequisiteId,
            concept.id(),
            tenant.accountId(),
            now));
    changes.append(
        tenant,
        List.of(
            CurriculumChange.prerequisiteAdded(
                concept, prerequisiteId, selectable.getFirst().name(), tenant.accountId(), now)));
  }

  private void requireCapacity(TenantContext tenant, UUID conceptId) {
    if (edges.countPrerequisites(tenant, conceptId) >= MAX_DIRECT_PREREQUISITES)
      throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_LIMIT);
  }

  @Override
  @Transactional
  public void remove(TenantContext tenant, UUID conceptId, UUID prerequisiteId) {
    access.requireAuthor(tenant);
    edges.lockGraph(tenant);
    access.activeSubjectOfConcept(tenant, conceptId);
    Concept concept = find(tenant, conceptId);
    String relatedName;
    if (edges.exists(tenant, prerequisiteId, conceptId)) {
      relatedName = find(tenant, prerequisiteId).name();
      edges.remove(tenant, prerequisiteId, conceptId);
    } else if (edges.platformExists(tenant, prerequisiteId, conceptId)) {
      relatedName =
          references.platformReleaseLabels(List.of(prerequisiteId)).stream()
              .findFirst()
              .map(ConceptReference::name)
              .orElseGet(prerequisiteId::toString);
      edges.removePlatform(tenant, prerequisiteId, conceptId);
    } else {
      throw new CurriculumNotFoundException();
    }
    changes.append(
        tenant,
        List.of(
            CurriculumChange.prerequisiteRemoved(
                concept, prerequisiteId, relatedName, tenant.accountId(), clock.instant())));
  }

  @Override
  @Transactional(readOnly = true)
  public ConceptPrerequisitesView direct(TenantContext tenant, UUID conceptId) {
    find(tenant, conceptId);
    return new ConceptPrerequisitesView(
        edges.chain(tenant, conceptId, true, 1).stream()
            .map(ConceptPrerequisiteChainView.Item::concept)
            .toList(),
        edges.chain(tenant, conceptId, false, 1).stream()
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
    find(tenant, conceptId);
    return new ConceptPrerequisiteChainView(
        edges.chain(tenant, conceptId, "UPSTREAM".equals(direction), maxDepth));
  }

  private Concept find(TenantContext tenant, UUID id) {
    return concepts.findById(tenant, id).orElseThrow(CurriculumNotFoundException::new);
  }
}
