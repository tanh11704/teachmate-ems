package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.questionbank.application.port.out.QuestionRevisionStore;
import com.ems.teachmate.questionbank.application.query.QuestionConceptLabel;
import com.ems.teachmate.questionbank.application.query.QuestionRevisionConcept;
import com.ems.teachmate.questionbank.application.query.QuestionUsagePage;
import com.ems.teachmate.questionbank.application.query.QuestionUsageView;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import com.ems.teachmate.questionbank.domain.exception.QuestionVersionConflictException;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.*;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.*;
import com.ems.teachmate.questionbank.infrastructure.persistence.snapshot.QuestionSnapshotCodec;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaQuestionRevisionStore implements QuestionRevisionStore {
  private final JpaQuestionRevisionRepository revisions;
  private final JpaQuestionPublicationRepository publications;
  private final JpaQuestionAttemptUsageRepository usages;
  private final QuestionSnapshotCodec snapshots;

  @Override
  public long countPublications(UUID workspaceId, UUID questionId, int version) {
    // The immutable pin stores the publication ID in the assessment_id key column.
    return publications.countByWorkspaceIdAndQuestionIdAndVersion(workspaceId, questionId, version);
  }

  @Override
  public boolean hasAttemptHistory(UUID workspaceId, UUID questionId) {
    return usages.existsByWorkspaceIdAndQuestionId(workspaceId, questionId)
        || usages.hasLegacyAttemptHistory(workspaceId, questionId);
  }

  @Override
  public boolean hasPublications(UUID workspaceId, UUID questionId) {
    return publications.existsByWorkspaceIdAndQuestionId(workspaceId, questionId);
  }

  @Override
  public QuestionUsagePage usageForAssessment(
      UUID workspaceId, UUID assessmentId, UUID questionId, int version, int page, int size) {
    Page<QuestionAttemptUsageEntity> result =
        usages.findByWorkspaceIdAndAssessmentIdAndQuestionIdAndVersion(
            workspaceId,
            assessmentId,
            questionId,
            version,
            PageRequest.of(
                page, size, Sort.by(Sort.Order.desc("recordedAt"), Sort.Order.desc("attemptId"))));
    return usagePage(result);
  }

  @Override
  public QuestionUsagePage usage(
      UUID workspaceId, UUID questionId, int version, int page, int size) {
    Page<QuestionAttemptUsageEntity> result =
        usages.findByWorkspaceIdAndQuestionIdAndVersion(
            workspaceId,
            questionId,
            version,
            PageRequest.of(
                page, size, Sort.by(Sort.Order.desc("recordedAt"), Sort.Order.desc("attemptId"))));
    return usagePage(result);
  }

  private QuestionUsagePage usagePage(Page<QuestionAttemptUsageEntity> result) {
    return new QuestionUsagePage(
        result.stream()
            .map(
                entry ->
                    new QuestionUsageView(
                        entry.getQuestionId(),
                        entry.getVersion(),
                        entry.getAssessmentId(),
                        entry.getAttemptId(),
                        entry.getRecordedAt()))
            .toList(),
        result.getNumber(),
        result.getSize(),
        result.getTotalElements(),
        result.hasNext());
  }

  @Override
  public void append(Question question, Map<UUID, QuestionConceptLabel> labels) {
    QuestionRevisionEntity revision = new QuestionRevisionEntity();
    revision.setWorkspaceId(question.workspaceId());
    revision.setQuestionId(question.id());
    revision.setVersion(question.version());
    revision.setSnapshot(snapshots.encode(question, labels));
    revisions.saveAndFlush(revision);
  }

  public Optional<Question> find(UUID workspaceId, UUID questionId, int version) {
    return revisions
        .findById(new QuestionRevisionEntity.Key(workspaceId, questionId, version))
        .map(entity -> snapshots.decode(entity.getSnapshot()));
  }

  @Override
  public List<QuestionRevisionConcept> concepts(UUID workspaceId, UUID questionId, int version) {
    return revisions
        .findById(new QuestionRevisionEntity.Key(workspaceId, questionId, version))
        .map(entity -> snapshots.decodeConceptMappings(entity.getSnapshot()))
        .orElse(List.of());
  }

  @Override
  public Map<QuestionVersionRef, List<QuestionRevisionConcept>> publishedConcepts(
      UUID workspaceId, UUID publicationId, Collection<QuestionVersionRef> refs) {
    if (refs.isEmpty()) return Map.of();
    Set<QuestionVersionRef> requested = new HashSet<>(refs);
    List<UUID> questionIds = refs.stream().map(QuestionVersionRef::questionId).distinct().toList();
    Map<QuestionVersionRef, List<QuestionRevisionConcept>> result = new HashMap<>();
    for (QuestionRevisionEntity revision :
        revisions.findPinned(workspaceId, publicationId, questionIds)) {
      QuestionVersionRef ref =
          new QuestionVersionRef(revision.getQuestionId(), revision.getVersion());
      if (requested.contains(ref))
        result.put(ref, snapshots.decodeConceptMappings(revision.getSnapshot()));
    }
    return result;
  }

  public Optional<Question> published(UUID workspaceId, UUID assessmentId, UUID questionId) {
    return publications
        .findById(new QuestionPublicationEntity.Key(workspaceId, assessmentId, questionId))
        .flatMap(entity -> find(workspaceId, questionId, entity.getVersion()));
  }

  public void pin(UUID workspaceId, UUID assessmentId, UUID questionId, int version) {
    publications.insertIfAbsent(workspaceId, assessmentId, questionId, version);
    QuestionPublicationEntity pinned =
        publications
            .findById(new QuestionPublicationEntity.Key(workspaceId, assessmentId, questionId))
            .orElseThrow(QuestionVersionConflictException::new);
    if (pinned.getVersion() != version) throw new QuestionVersionConflictException();
  }

  public void recordAttempt(UUID workspaceId, UUID assessmentId, UUID attemptId, UUID questionId) {
    usages.insertIfAbsent(workspaceId, assessmentId, attemptId, questionId);
    QuestionAttemptUsageEntity usage =
        usages
            .findById(new QuestionAttemptUsageEntity.Key(workspaceId, attemptId, questionId))
            .orElseThrow(QuestionVersionConflictException::new);
    if (!usage.getAssessmentId().equals(assessmentId)) throw new QuestionVersionConflictException();
  }
}
