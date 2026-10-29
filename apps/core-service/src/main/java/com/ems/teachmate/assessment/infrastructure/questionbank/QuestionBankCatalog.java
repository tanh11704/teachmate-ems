package com.ems.teachmate.assessment.infrastructure.questionbank;

import com.ems.teachmate.assessment.application.port.out.QuestionCatalog;
import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.questionbank.application.port.in.QuestionSelectionUseCase;
import com.ems.teachmate.questionbank.application.query.*;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class QuestionBankCatalog implements QuestionCatalog {
  private final QuestionSelectionUseCase selection;

  @Override
  public List<CatalogQuestion> resolve(
      TenantContext tenant, List<ItemRef> refs, Set<ItemRef> requireCurrent) {
    try {
      return selection
          .resolve(
              tenant,
              refs.stream().map(r -> new QuestionVersionRef(r.questionId(), r.version())).toList(),
              requireCurrent.stream()
                  .map(r -> new QuestionVersionRef(r.questionId(), r.version()))
                  .collect(Collectors.toSet()))
          .stream()
          .map(
              q ->
                  new CatalogQuestion(
                      q.questionId(),
                      q.version(),
                      q.latestVersion(),
                      CatalogQuestion.Eligibility.valueOf(q.eligibility().name()),
                      q.eligibility() == SelectableQuestion.Eligibility.ELIGIBLE
                          ? new CatalogQuestion.Preview(
                              q.content(),
                              q.type().name(),
                              q.options().stream()
                                  .map(o -> new CatalogQuestion.Option(o.itemKey(), o.content()))
                                  .toList(),
                              q.shortAnswerMaxLength(),
                              q.subject(),
                              q.cognitiveLevel().name(),
                              q.expectedTimeSeconds(),
                              q.concepts())
                          : null))
          .toList();
    } catch (QuestionAccessDeniedException exception) {
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
    }
  }
}
