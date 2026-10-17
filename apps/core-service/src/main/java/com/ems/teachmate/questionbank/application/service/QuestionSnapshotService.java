package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.application.port.out.*;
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
  public Question publish(
      TenantContext tenant, UUID assessmentId, UUID questionId, int expectedVersion) {
    authorize(tenant, "CONTENT_AUTHOR");
    Question current =
        questions
            .findForUpdate(tenant.tenantId(), questionId)
            .orElseThrow(QuestionNotFoundException::new);
    visible(tenant, current);
    current.requirePublishableVersion(expectedVersion);
    Question snapshot =
        revisions
            .find(tenant.tenantId(), questionId, expectedVersion)
            .orElseThrow(QuestionNotFoundException::new);
    revisions.pin(tenant.tenantId(), assessmentId, questionId, expectedVersion);
    return snapshot;
  }

  @Override
  @Transactional(readOnly = true)
  public Question published(TenantContext tenant, UUID assessmentId, UUID questionId) {
    authorize(tenant, "CONTENT_AUTHOR");
    return findPublished(tenant, assessmentId, questionId);
  }

  private Question findPublished(TenantContext tenant, UUID assessmentId, UUID questionId) {
    Question snapshot =
        revisions
            .published(tenant.tenantId(), assessmentId, questionId)
            .orElseThrow(QuestionNotFoundException::new);
    visible(tenant, snapshot);
    return snapshot;
  }

  @Override
  @Transactional
  public void recordAttempt(
      TenantContext tenant, UUID assessmentId, UUID attemptId, UUID questionId) {
    authorize(tenant, "CONTENT_AUTHOR");
    findPublished(tenant, assessmentId, questionId);
    revisions.recordAttempt(tenant.tenantId(), assessmentId, attemptId, questionId);
  }

  private void authorize(TenantContext tenant, String permission) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission))
      throw new QuestionAccessDeniedException();
  }

  private void visible(TenantContext tenant, Question question) {
    if (!question.isReadableBy(tenant.accountId())) throw new QuestionNotFoundException();
  }
}
