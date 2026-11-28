package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.questionbank.application.port.out.QuestionImportStore;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionImportEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.mapper.QuestionImportMapper;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionImportRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
@RequiredArgsConstructor
class JpaQuestionImportStore implements QuestionImportStore {
  private final JpaQuestionImportRepository repository;
  private final QuestionImportMapper mapper;
  private final ObjectMapper json;
  private final EntityManager em;

  @Override
  public boolean tryPurgeLock() {
    return (Boolean)
        em.createNativeQuery("select pg_try_advisory_xact_lock(187, 1)", Boolean.class)
            .getSingleResult();
  }

  @Override
  public List<UUID> purgeCandidates(Instant completed, Instant failed, Instant review) {
    return em.createQuery(
            "select i.id from QuestionImportEntity i where i.sourcePurgedAt is null and "
                + "((i.status=com.ems.teachmate.questionbank.domain.model.ImportStatus.COMPLETED and i.completedAt<=:completed) or "
                + "(i.status=com.ems.teachmate.questionbank.domain.model.ImportStatus.FAILED and i.updatedAt<=:failed) or "
                + "(i.status=com.ems.teachmate.questionbank.domain.model.ImportStatus.REVIEW_REQUIRED and i.updatedAt<=:review)) order by i.id",
            UUID.class)
        .setParameter("completed", completed)
        .setParameter("failed", failed)
        .setParameter("review", review)
        .getResultList();
  }

  @Override
  public void lockOwner(UUID ownerId) {
    em.createNativeQuery(
            "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(:owner, 142))", Integer.class)
        .setParameter("owner", ownerId.toString())
        .getSingleResult();
  }

  @Override
  public long activeCount(UUID workspaceId, UUID ownerId) {
    return em.createQuery(
            "select count(i) from QuestionImportEntity i where i.workspaceId=:workspace and i.ownerId=:owner and i.status in (com.ems.teachmate.questionbank.domain.model.ImportStatus.QUEUED,com.ems.teachmate.questionbank.domain.model.ImportStatus.PROCESSING)",
            Long.class)
        .setParameter("workspace", workspaceId)
        .setParameter("owner", ownerId)
        .getSingleResult();
  }

  @Override
  public List<QuestionImport> list(UUID workspaceId, UUID ownerId, ImportStatus status, int page) {
    String filter = status == null ? "" : " and i.status=:status";
    TypedQuery<QuestionImportEntity> query =
        em.createQuery(
                "select i from QuestionImportEntity i where i.workspaceId=:workspace and i.ownerId=:owner"
                    + filter
                    + " order by i.createdAt desc,i.id",
                QuestionImportEntity.class)
            .setParameter("workspace", workspaceId)
            .setParameter("owner", ownerId);
    if (status != null) query.setParameter("status", status);
    return query.setFirstResult(page * 20).setMaxResults(20).getResultList().stream()
        .map(this::domain)
        .toList();
  }

  @Override
  public List<UUID> queued(int limit) {
    return em.createQuery(
            "select i.id from QuestionImportEntity i where i.status=com.ems.teachmate.questionbank.domain.model.ImportStatus.QUEUED order by i.createdAt",
            UUID.class)
        .setMaxResults(limit)
        .getResultList();
  }

  @Override
  public List<UUID> expired(Instant now) {
    return em.createQuery(
            "select i.id from QuestionImportEntity i where i.status=com.ems.teachmate.questionbank.domain.model.ImportStatus.PROCESSING and i.leaseUntil<:now",
            UUID.class)
        .setParameter("now", now)
        .setMaxResults(100)
        .getResultList();
  }

  @Override
  public Optional<QuestionImport> lockInternal(UUID id) {
    return repository.lockInternal(id).map(this::domain);
  }

  @Override
  public Optional<QuestionImport> claim(UUID id, Instant now) {
    return repository.claim(id, now, now.plusSeconds(120)) == 0
        ? Optional.empty()
        : repository.findById(id).map(this::domain);
  }

  @Override
  public QuestionImport save(QuestionImport batch) {
    QuestionImportEntity entity = mapper.toEntity(batch);
    entity.setCandidates(json.writeValueAsString(batch.candidates()));
    repository.save(entity);
    return batch;
  }

  @Override
  public Optional<QuestionImport> findByRequestKey(
      UUID workspaceId, UUID ownerId, UUID requestKey) {
    return repository
        .findByWorkspaceIdAndOwnerIdAndRequestKey(workspaceId, ownerId, requestKey)
        .map(this::domain);
  }

  @Override
  public Optional<QuestionImport> find(UUID workspaceId, UUID ownerId, UUID id, boolean forUpdate) {
    return (forUpdate
            ? repository.lock(id, workspaceId, ownerId)
            : repository.findByIdAndWorkspaceIdAndOwnerId(id, workspaceId, ownerId))
        .map(this::domain);
  }

  private QuestionImport domain(QuestionImportEntity e) {
    return new QuestionImport(
        e.getId(),
        e.getWorkspaceId(),
        e.getOwnerId(),
        e.getFileName(),
        e.getContentType(),
        e.getObjectKey(),
        e.getRequestKey(),
        e.getSourceHash(),
        e.getExtractorVersion(),
        e.getCandidates() == null
            ? List.of()
            : Arrays.asList(json.readValue(e.getCandidates(), ExtractedQuestion[].class)),
        e.getCreatedAt(),
        e.getStatus(),
        e.getAttempts(),
        e.getManualRetries(),
        e.getCheckpoint(),
        e.getErrorCode(),
        e.getLeaseUntil(),
        e.getPageCount(),
        e.getSubject(),
        e.getUpdatedAt(),
        e.getCompletedAt(),
        e.getSourcePurgedAt());
  }
}
