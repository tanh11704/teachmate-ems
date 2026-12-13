package com.ems.teachmate.assessment.infrastructure.questionbank;

import com.ems.teachmate.assessment.application.port.out.ItemAnalysisQuestions;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.ItemAnalysisQuestion;
import com.ems.teachmate.assessment.domain.model.ItemAnalysisQuestion.Kind;
import com.ems.teachmate.assessment.domain.model.ItemAnalysisQuestion.Option;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class QuestionBankItemAnalysisQuestions implements ItemAnalysisQuestions {
  private final QuestionSnapshotUseCase snapshots;

  @Override
  public List<ItemAnalysisQuestion> pinned(
      TenantContext tenant, UUID publicationId, List<UUID> questionIds) {
    try {
      return snapshots.contentForItemAnalysis(tenant, publicationId, questionIds).stream()
          .map(
              question ->
                  new ItemAnalysisQuestion(
                      question.questionId(),
                      question.version(),
                      question.content(),
                      Kind.valueOf(question.type().name()),
                      question.answerItems().stream()
                          .map(option -> new Option(option.itemKey(), option.content()))
                          .toList()))
          .toList();
    } catch (QuestionNotFoundException exception) {
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_NOT_FOUND, null);
    } catch (QuestionAccessDeniedException exception) {
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
    }
  }
}
