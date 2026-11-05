package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.ConceptEntity;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper.ConceptMapper;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository.JpaConceptRepository;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaConceptStore implements ConceptStore {
  private static final Set<String> UNIQUE_NAMES = Set.of("uq_concepts_topic_name");
  private final JpaConceptRepository repository;
  private final ConceptMapper mapper;

  @Override
  public Concept create(TenantContext tenant, Concept concept) {
    return save(tenant, concept);
  }

  @Override
  public Concept save(TenantContext tenant, Concept concept) {
    return saveAll(tenant, List.of(concept)).getFirst();
  }

  @Override
  public List<Concept> saveAll(TenantContext tenant, List<Concept> concepts) {
    if (concepts.stream().anyMatch(concept -> !tenant.tenantId().equals(concept.workspaceId())))
      throw new CurriculumAccessDeniedException();
    List<ConceptEntity> entities = concepts.stream().map(mapper::toEntity).toList();
    try {
      return repository.saveAllAndFlush(entities).stream().map(mapper::toDomain).toList();
    } catch (DataIntegrityViolationException exception) {
      if (CurriculumConstraints.violates(exception, UNIQUE_NAMES))
        throw new InvalidCurriculumDataException(CurriculumErrorCode.NAME_DUPLICATE, "/name");
      throw exception;
    }
  }

  @Override
  public void delete(TenantContext tenant, Concept concept) {
    ConceptEntity entity =
        repository
            .findByIdAndWorkspaceId(concept.id(), tenant.tenantId())
            .orElseThrow(CurriculumNotFoundException::new);
    try {
      repository.delete(entity);
      repository.flush();
    } catch (DataIntegrityViolationException exception) {
      // Concepts have no children, so any foreign key blocking the delete is an external reference
      // (question mappings from TM-45, prerequisites from TM-43) without naming each constraint.
      if (CurriculumConstraints.violatesForeignKey(exception))
        throw new CurriculumConflictException(CurriculumErrorCode.CONCEPT_IN_USE);
      throw exception;
    }
  }

  @Override
  public Optional<Concept> findById(TenantContext tenant, UUID conceptId) {
    return repository.findByIdAndWorkspaceId(conceptId, tenant.tenantId()).map(mapper::toDomain);
  }

  @Override
  public Optional<Concept> findForUpdate(TenantContext tenant, UUID conceptId) {
    return repository.findForUpdate(tenant.tenantId(), conceptId).map(mapper::toDomain);
  }

  @Override
  public List<Concept> findByLessonForUpdate(TenantContext tenant, UUID lessonId) {
    return repository.findByLessonForUpdate(tenant.tenantId(), lessonId).stream()
        .map(mapper::toDomain)
        .sorted(
            Comparator.comparingInt(Concept::sortOrder)
                .thenComparing(concept -> concept.id().toString()))
        .toList();
  }

  @Override
  public List<Concept> findByLesson(TenantContext tenant, UUID lessonId) {
    return repository
        .findByWorkspaceIdAndTopicIdOrderBySortOrderAscIdAsc(tenant.tenantId(), lessonId)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<Concept> findBySubject(TenantContext tenant, UUID subjectId) {
    return repository
        .findByWorkspaceIdAndSubjectIdOrderBySortOrderAscIdAsc(tenant.tenantId(), subjectId)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }
}
