package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.port.in.QuestionSelectionUseCase;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.application.query.*;
import com.ems.teachmate.questionbank.application.query.SelectableQuestion.Eligibility;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.questionbank.domain.service.QuestionAnswerPolicy;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class QuestionSelectionService implements QuestionSelectionUseCase {
  private final QuestionStore questions;
  private final QuestionRevisionStore revisions;
  private final RbacStore rbac;

  @Override
  @Transactional(readOnly = true, noRollbackFor = QuestionAccessDeniedException.class)
  public List<SelectableQuestion> resolve(
      TenantContext tenant, List<QuestionVersionRef> refs, Set<QuestionVersionRef> requireCurrent) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
      throw new QuestionAccessDeniedException();
    return refs.stream().map(ref -> resolveOne(tenant, ref, requireCurrent.contains(ref))).toList();
  }

  private SelectableQuestion resolveOne(
      TenantContext tenant, QuestionVersionRef ref, boolean requireCurrent) {
    Question current = questions.findById(tenant.tenantId(), ref.questionId()).orElse(null);
    if (current == null) return SelectableQuestion.unavailable(ref, 0, Eligibility.NOT_FOUND);
    int latest = current.version();
    if (current.visibility() == QuestionVisibility.LICENSED)
      return SelectableQuestion.unavailable(ref, latest, Eligibility.LICENSE_REQUIRED);
    if (!current.isReadableBy(tenant.accountId()))
      return SelectableQuestion.unavailable(ref, 0, Eligibility.NOT_FOUND);
    Question revision =
        revisions.find(tenant.tenantId(), ref.questionId(), ref.version()).orElse(null);
    if (revision == null) return SelectableQuestion.unavailable(ref, latest, Eligibility.NOT_FOUND);
    if (revision.visibility() == QuestionVisibility.LICENSED)
      return SelectableQuestion.unavailable(ref, latest, Eligibility.LICENSE_REQUIRED);
    // Sharing a current question must never reveal a historical PRIVATE revision.
    if (!revision.isReadableBy(tenant.accountId()))
      return SelectableQuestion.unavailable(ref, latest, Eligibility.NOT_FOUND);
    if (!revision.distributable())
      return SelectableQuestion.unavailable(ref, latest, Eligibility.NOT_READY);
    try {
      QuestionAnswerPolicy.validate(
          revision.type(),
          revision.answerItems(),
          revision.shortAnswer(),
          revision.shortAnswerMaxLength(),
          revision.gradingGuide());
    } catch (InvalidQuestionAnswerException exception) {
      return SelectableQuestion.unavailable(ref, latest, Eligibility.NOT_READY);
    }
    if (requireCurrent && latest != ref.version())
      return SelectableQuestion.unavailable(ref, latest, Eligibility.VERSION_OUTDATED);
    if (requireCurrent && !current.distributable())
      return SelectableQuestion.unavailable(ref, latest, Eligibility.NOT_READY);
    return SelectableQuestion.eligible(
        revision, latest, revisions.concepts(tenant.tenantId(), ref.questionId(), ref.version()));
  }
}
