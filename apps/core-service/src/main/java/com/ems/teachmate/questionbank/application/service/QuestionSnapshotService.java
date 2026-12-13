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
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

  @Override
  @Transactional(readOnly = true)
  public Question revision(TenantContext tenant, UUID questionId, int version) {
    authorize(tenant, "CONTENT_READ");
    visible(
        tenant,
        questions
            .findById(tenant.tenantId(), questionId)
            .orElseThrow(QuestionNotFoundException::new));
    Question result =
        revisions
            .find(tenant.tenantId(), questionId, version)
            .orElseThrow(QuestionNotFoundException::new);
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
