package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.command.AssessmentSnapshotPermission;
import com.ems.teachmate.questionbank.application.command.AuthorizedAssessmentContext;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.application.query.PublishedQuestionReference;
import com.ems.teachmate.questionbank.application.query.QuestionGradingKey;
import com.ems.teachmate.questionbank.application.query.QuestionUsagePage;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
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
  @Transactional
  public PublishedQuestionReference publish(
      TenantContext tenant,
      AuthorizedAssessmentContext assessment,
      UUID questionId,
      int expectedVersion) {
    requireAssessmentPermission(assessment, AssessmentSnapshotPermission.PUBLISH);
    if (!tenant.tenantId().equals(assessment.workspaceId())
        || !tenant.accountId().equals(assessment.principalId()))
      throw new QuestionAccessDeniedException();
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
    revisions.pin(tenant.tenantId(), assessment.assessmentId(), questionId, expectedVersion);
    return new PublishedQuestionReference(
        tenant.tenantId(), assessment.assessmentId(), questionId, expectedVersion);
  }

  @Override
  @Transactional(readOnly = true)
  public AttemptQuestionContent contentForAttempt(
      AuthorizedAssessmentContext assessment, UUID questionId) {
    requireAssessmentPermission(assessment, AssessmentSnapshotPermission.CONTENT_FOR_ATTEMPT);
    return AttemptQuestionContent.from(findPublished(assessment, questionId));
  }

  @Override
  @Transactional(readOnly = true)
  public QuestionGradingKey gradingKey(AuthorizedAssessmentContext assessment, UUID questionId) {
    requireAssessmentPermission(assessment, AssessmentSnapshotPermission.GRADING_KEY);
    return QuestionGradingKey.from(findPublished(assessment, questionId));
  }

  private Question findPublished(AuthorizedAssessmentContext assessment, UUID questionId) {
    return revisions
        .published(assessment.workspaceId(), assessment.assessmentId(), questionId)
        .orElseThrow(QuestionNotFoundException::new);
  }

  @Override
  @Transactional
  public void recordAttempt(AuthorizedAssessmentContext assessment, UUID questionId) {
    requireAssessmentPermission(assessment, AssessmentSnapshotPermission.RECORD_ATTEMPT);
    if (assessment.attemptId() == null) throw new QuestionAccessDeniedException();
    findPublished(assessment, questionId);
    revisions.recordAttempt(
        assessment.workspaceId(), assessment.assessmentId(), assessment.attemptId(), questionId);
  }

  @Override
  @Transactional(readOnly = true)
  public QuestionUsagePage usageForAssessment(
      AuthorizedAssessmentContext assessment, UUID questionId, int page, int size) {
    requireAssessmentPermission(assessment, AssessmentSnapshotPermission.TRACE_USAGE);
    validatePage(page, size);
    Question snapshot = findPublished(assessment, questionId);
    return revisions.usageForAssessment(
        assessment.workspaceId(),
        assessment.assessmentId(),
        questionId,
        snapshot.version(),
        page,
        size);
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

  private void requireAssessmentPermission(
      AuthorizedAssessmentContext assessment, AssessmentSnapshotPermission permission) {
    if (assessment == null || !assessment.permissions().contains(permission))
      throw new QuestionAccessDeniedException();
  }

  private void authorize(TenantContext tenant, String permission) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission))
      throw new QuestionAccessDeniedException();
  }

  private void visible(TenantContext tenant, Question question) {
    if (!question.isReadableBy(tenant.accountId())) throw new QuestionNotFoundException();
  }
}
