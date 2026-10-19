package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.TopicEntity;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper.TopicMapper;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository.JpaTopicRepository;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaTopicStore implements TopicStore {
  private static final Set<String> UNIQUE_NAMES =
      Set.of("uq_topics_subject_chapter_name", "uq_topics_parent_lesson_name");
  private static final Set<String> CHILD_REFERENCES =
      Set.of("fk_topics_parent", "fk_concepts_topic");
  private final JpaTopicRepository repository;
  private final TopicMapper mapper;

  @Override
  public Topic create(TenantContext tenant, Topic topic) {
    return save(tenant, topic);
  }

  @Override
  public Topic save(TenantContext tenant, Topic topic) {
    return saveAll(tenant, List.of(topic)).getFirst();
  }

  @Override
  public List<Topic> saveAll(TenantContext tenant, List<Topic> topics) {
    if (topics.stream().anyMatch(topic -> !tenant.tenantId().equals(topic.workspaceId())))
      throw new CurriculumAccessDeniedException();
    List<TopicEntity> entities = topics.stream().map(mapper::toEntity).toList();
    try {
      return repository.saveAllAndFlush(entities).stream().map(mapper::toDomain).toList();
    } catch (DataIntegrityViolationException exception) {
      if (CurriculumConstraints.violates(exception, UNIQUE_NAMES))
        throw new InvalidCurriculumDataException(CurriculumErrorCode.NAME_DUPLICATE, "/name");
      throw exception;
    }
  }

  @Override
  public void delete(TenantContext tenant, Topic topic) {
    TopicEntity entity =
        repository
            .findByIdAndWorkspaceId(topic.id(), tenant.tenantId())
            .orElseThrow(CurriculumNotFoundException::new);
    try {
      repository.delete(entity);
      repository.flush();
    } catch (DataIntegrityViolationException exception) {
      if (CurriculumConstraints.violates(exception, CHILD_REFERENCES))
        throw new CurriculumConflictException(CurriculumErrorCode.HAS_CHILDREN);
      throw exception;
    }
  }

  @Override
  public Optional<Topic> findById(TenantContext tenant, UUID topicId) {
    return repository.findByIdAndWorkspaceId(topicId, tenant.tenantId()).map(mapper::toDomain);
  }

  @Override
  public List<Topic> findChildren(TenantContext tenant, UUID subjectId, UUID parentId) {
    List<TopicEntity> children =
        parentId == null
            ? repository.findByWorkspaceIdAndSubjectIdAndParentIdIsNullOrderBySortOrderAscIdAsc(
                tenant.tenantId(), subjectId)
            : repository.findByWorkspaceIdAndSubjectIdAndParentIdOrderBySortOrderAscIdAsc(
                tenant.tenantId(), subjectId, parentId);
    return children.stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<Topic> findBySubject(TenantContext tenant, UUID subjectId) {
    return repository
        .findByWorkspaceIdAndSubjectIdOrderBySortOrderAscIdAsc(tenant.tenantId(), subjectId)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }
}
