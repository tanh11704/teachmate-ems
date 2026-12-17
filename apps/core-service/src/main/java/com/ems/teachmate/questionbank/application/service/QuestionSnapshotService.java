package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.command.AssessmentSnapshotPermission;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.application.query.PublishedQuestionConcepts;
import com.ems.teachmate.questionbank.application.query.PublishedQuestionReference;
import com.ems.teachmate.questionbank.application.query.QuestionGradingKey;
import com.ems.teachmate.questionbank.application.query.QuestionRevisionConcept;
import com.ems.teachmate.questionbank.application.query.QuestionUsagePage;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class QuestionSnapshotService implements QuestionSnapshotUseCase {
  private final QuestionStore questions;
  private final QuestionRevisionStore revisions;
  private final RbacStore rbac;
  private final AssessmentAccessVerifier assessmentAccess;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true)
  public Question revision(TenantContext tenant, UUID questionId, int version) {
    requireReadableQuestion(tenant, questionId);
    return readableRevision(tenant, questionId, version, false);
  }

  private void requireReadableQuestion(TenantContext tenant, UUID questionId) {
    authorize(tenant, "CONTENT_READ");
    visible(
        tenant,
        questions
            .findById(tenant.tenantId(), questionId)
            .orElseThrow(QuestionNotFoundException::new));
  }

  private Question readableRevision(
      TenantContext tenant, UUID questionId, int version, boolean correction) {
    Question result =
        revisions
            .find(tenant.tenantId(), questionId, version)
            .orElseThrow(
                () ->
                    correction
                        ? new QuestionCorrectionException(
                            QuestionCorrectionException.Error.VERSION_INVALID)
                        : new QuestionNotFoundException());
    visible(tenant, result);
    return result;
  }

  @Override
  @Transactional(readOnly = true)
  public List<QuestionRevisionConcept> revisionConcepts(
      TenantContext tenant, UUID questionId, int version) {
    revision(tenant, questionId, version);
    return revisions.concepts(tenant.tenantId(), questionId, version);
  }

  @Override
  @Transactional
  public PublishedQuestionReference publish(
      TenantContext tenant, UUID assessmentId, UUID questionId, int expectedVersion) {
    assessmentAccess.verify(tenant, assessmentId, null, AssessmentSnapshotPermission.PUBLISH);
    authorize(tenant, "CONTENT_AUTHOR");
    Question current =
        questions
            .findForUpdate(tenant.tenantId(), questionId)
            .orElseThrow(QuestionNotFoundException::new);
    visible(tenant, current);
    current.requirePublishableVersion(expectedVersion);
    revisions
        .find(tenant.tenantId(), questionId, expectedVersion)
        .orElseThrow(QuestionNotFoundException::new);
    revisions.pin(tenant.tenantId(), assessmentId, questionId, expectedVersion);
    return new PublishedQuestionReference(
        tenant.tenantId(), assessmentId, questionId, expectedVersion);
  }

  @Override
  @Transactional(readOnly = true)
  public List<PublishedQuestionConcepts> publishedConcepts(
      TenantContext tenant, UUID publicationId, List<QuestionVersionRef> refs) {
    assessmentAccess.verify(tenant, publicationId, null, AssessmentSnapshotPermission.SCOPE_READ);
    return pinnedConcepts(tenant, publicationId, refs);
  }

  @Override
  @Transactional(readOnly = true)
  public List<PublishedQuestionConcepts> publishedConceptsForAttempt(
      TenantContext tenant, UUID publicationId, UUID attemptId, List<QuestionVersionRef> refs) {
    if (attemptId == null) throw new QuestionAccessDeniedException();
    assessmentAccess.verify(
        tenant, publicationId, attemptId, AssessmentSnapshotPermission.EVIDENCE_FOR_ATTEMPT);
    return pinnedConcepts(tenant, publicationId, refs);
  }

  private List<PublishedQuestionConcepts> pinnedConcepts(
      TenantContext tenant, UUID publicationId, List<QuestionVersionRef> refs) {
    Map<QuestionVersionRef, List<QuestionRevisionConcept>> pinned =
        revisions.publishedConcepts(tenant.tenantId(), publicationId, refs);
    if (!pinned.keySet().containsAll(refs)) throw new QuestionAccessDeniedException();
    return refs.stream()
        .map(ref -> new PublishedQuestionConcepts(ref.questionId(), ref.version(), pinned.get(ref)))
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public AttemptQuestionContent contentForAttempt(
      TenantContext tenant, UUID assessmentId, UUID attemptId, UUID questionId) {
    if (attemptId == null) throw new QuestionAccessDeniedException();
    assessmentAccess.verify(
        tenant, assessmentId, attemptId, AssessmentSnapshotPermission.CONTENT_FOR_ATTEMPT);
    return AttemptQuestionContent.from(findPublished(tenant, assessmentId, questionId));
  }

  @Override
  @Transactional(readOnly = true)
  public List<AttemptQuestionContent> contentForItemAnalysis(
      TenantContext tenant, UUID publicationId, List<UUID> questionIds) {
    assessmentAccess.verify(
        tenant, publicationId, null, AssessmentSnapshotPermission.CONTENT_FOR_ITEM_ANALYSIS);
    Map<UUID, Question> published =
        revisions.publishedSnapshots(tenant.tenantId(), publicationId, questionIds);
    return questionIds.stream()
        .map(
            questionId -> {
              Question snapshot = published.get(questionId);
              if (snapshot == null) throw new QuestionNotFoundException();
              return AttemptQuestionContent.from(snapshot);
            })
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public QuestionGradingKey gradingKey(TenantContext tenant, UUID assessmentId, UUID questionId) {
    assessmentAccess.verify(tenant, assessmentId, null, AssessmentSnapshotPermission.GRADING_KEY);
    return QuestionGradingKey.from(findPublished(tenant, assessmentId, questionId));
  }

  @Override
  @Transactional(readOnly = true)
  public QuestionGradingKey gradingKeyForAttempt(
      TenantContext tenant, UUID publicationId, UUID attemptId, UUID questionId) {
    if (attemptId == null) throw new QuestionAccessDeniedException();
    assessmentAccess.verify(
        tenant, publicationId, attemptId, AssessmentSnapshotPermission.GRADING_KEY);
    return QuestionGradingKey.from(findPublished(tenant, publicationId, questionId));
  }

  @Override
  @Transactional(readOnly = true)
  public QuestionGradingKey correctionCandidate(
      TenantContext tenant, UUID publicationId, UUID questionId, int toVersion) {
    Question pinned = correctionPin(tenant, publicationId, questionId);
    return candidate(tenant, pinned, toVersion);
  }

  @Override
  @Transactional
  public QuestionGradingKey recordCorrection(
      TenantContext tenant, UUID publicationId, UUID questionId, int toVersion, String reason) {
    Question pinned = correctionPin(tenant, publicationId, questionId);
    QuestionGradingKey key = candidate(tenant, pinned, toVersion);
    revisions.recordCorrection(
        tenant.tenantId(),
        publicationId,
        questionId,
        pinned.version(),
        toVersion,
        reason,
        tenant.accountId(),
        clock.instant().truncatedTo(ChronoUnit.MICROS),
        tenant.correlationId());
    return key;
  }

  private Question correctionPin(TenantContext tenant, UUID publicationId, UUID questionId) {
    assessmentAccess.verify(tenant, publicationId, null, AssessmentSnapshotPermission.CORRECT_KEY);
    return findPublished(tenant, publicationId, questionId);
  }

  private QuestionGradingKey candidate(TenantContext tenant, Question pinned, int toVersion) {
    try {
      requireReadableQuestion(tenant, pinned.id());
    } catch (QuestionAccessDeniedException denied) {
      throw new QuestionNotFoundException();
    }
    Question corrected = readableRevision(tenant, pinned.id(), toVersion, true);
    if (toVersion <= pinned.version())
      throw new QuestionCorrectionException(QuestionCorrectionException.Error.VERSION_INVALID);
    if (pinned.type() == QuestionType.ESSAY)
      throw new QuestionCorrectionException(QuestionCorrectionException.Error.TYPE_UNSUPPORTED);
    if (pinned.type() != corrected.type() || !answerKeys(pinned).equals(answerKeys(corrected)))
      throw new QuestionCorrectionException(QuestionCorrectionException.Error.KEY_INCOMPATIBLE);
    return QuestionGradingKey.from(corrected);
  }

  private Set<String> answerKeys(Question question) {
    return question.answerItems().stream().map(AnswerItem::itemKey).collect(Collectors.toSet());
  }

  @Override
  @Transactional(readOnly = true)
  public QuestionGradingKey gradingKeyAt(
      TenantContext tenant, UUID publicationId, UUID attemptId, UUID questionId, Integer version) {
    assessmentAccess.verify(
        tenant, publicationId, attemptId, AssessmentSnapshotPermission.GRADING_KEY);
    Question pinned = findPublished(tenant, publicationId, questionId);
    if (version != null && version == pinned.version()) return QuestionGradingKey.from(pinned);
    return revisions
        .correction(tenant.tenantId(), publicationId, questionId, version)
        .map(QuestionGradingKey::from)
        .orElseGet(
            () -> {
              if (version != null) throw new QuestionNotFoundException();
              return QuestionGradingKey.from(pinned);
            });
  }

  private Question findPublished(TenantContext tenant, UUID assessmentId, UUID questionId) {
    return revisions
        .published(tenant.tenantId(), assessmentId, questionId)
        .orElseThrow(QuestionNotFoundException::new);
  }

  @Override
  @Transactional
  public void recordAttempt(
      TenantContext tenant, UUID assessmentId, UUID attemptId, UUID questionId) {
    if (attemptId == null) throw new QuestionAccessDeniedException();
    assessmentAccess.verify(
        tenant, assessmentId, attemptId, AssessmentSnapshotPermission.RECORD_ATTEMPT);
    findPublished(tenant, assessmentId, questionId);
    revisions.recordAttempt(tenant.tenantId(), assessmentId, attemptId, questionId);
  }

  @Override
  @Transactional(readOnly = true)
  public QuestionUsagePage usageForAssessment(
      TenantContext tenant, UUID assessmentId, UUID questionId, int page, int size) {
    assessmentAccess.verify(tenant, assessmentId, null, AssessmentSnapshotPermission.TRACE_USAGE);
    validatePage(page, size);
    Question snapshot = findPublished(tenant, assessmentId, questionId);
    return revisions.usageForAssessment(
        tenant.tenantId(), assessmentId, questionId, snapshot.version(), page, size);
  }

  @Override
  @Transactional(readOnly = true)
  public QuestionUsagePage usage(
      TenantContext tenant, UUID questionId, int version, int page, int size) {
    validatePage(page, size);
    revision(tenant, questionId, version);
    return revisions.usage(tenant.tenantId(), questionId, version, page, size);
  }

  private void validatePage(int page, int size) {
    if (page < 0 || size < 1 || size > 100) throw new InvalidQuestionUsageQueryException();
  }

  private void authorize(TenantContext tenant, String permission) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission))
      throw new QuestionAccessDeniedException();
  }

  private void visible(TenantContext tenant, Question question) {
    if (!question.isReadableBy(tenant.accountId())) throw new QuestionNotFoundException();
  }
}
