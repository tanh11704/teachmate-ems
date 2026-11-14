package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.port.in.QuestionCandidateUseCase;
import com.ems.teachmate.questionbank.application.port.out.QuestionStore;
import com.ems.teachmate.questionbank.application.query.*;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.service.QuestionAnswerPolicy;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class QuestionCandidateService implements QuestionCandidateUseCase {
  public static final int MAX_CANDIDATES_PER_CELL = 1000;
  private final QuestionStore questions;
  private final RbacStore rbac;

  @Override
  @Transactional(readOnly = true, noRollbackFor = QuestionAccessDeniedException.class)
  public List<CandidatePool> candidates(TenantContext tenant, List<CandidateCriteria> criteria) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
      throw new QuestionAccessDeniedException();
    List<CandidatePool> result = new ArrayList<>();
    for (CandidateCriteria cell : criteria) {
      List<Question> found =
          questions.findDistributableCandidates(
              tenant.tenantId(),
              tenant.accountId(),
              cell.conceptId(),
              cell.cognitiveLevel(),
              MAX_CANDIDATES_PER_CELL + 1);
      List<QuestionVersionRef> eligible = new ArrayList<>();
      for (Question question : found.subList(0, Math.min(found.size(), MAX_CANDIDATES_PER_CELL))) {
        if (!question.distributable() || !question.isReadableBy(tenant.accountId())) continue;
        try {
          QuestionAnswerPolicy.validate(
              question.type(),
              question.answerItems(),
              question.shortAnswer(),
              question.shortAnswerMaxLength(),
              question.gradingGuide());
        } catch (InvalidQuestionAnswerException exception) {
          continue;
        }
        eligible.add(new QuestionVersionRef(question.id(), question.version()));
      }
      result.add(new CandidatePool(cell, eligible, found.size() > MAX_CANDIDATES_PER_CELL));
    }
    return List.copyOf(result);
  }
}
