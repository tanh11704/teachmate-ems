package com.ems.teachmate.assessment.infrastructure.questionbank;

import com.ems.teachmate.assessment.application.port.out.PublishedItemConcepts;
import com.ems.teachmate.assessment.application.query.ItemRef;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.application.query.PublishedQuestionConcepts;
import com.ems.teachmate.questionbank.application.query.QuestionRevisionConcept;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class QuestionBankItemConcepts implements PublishedItemConcepts {
  private final QuestionSnapshotUseCase snapshots;

  @Override
  public Map<UUID, Set<UUID>> conceptIdsByQuestion(
      TenantContext tenant, UUID publicationId, List<ItemRef> items) {
    List<QuestionVersionRef> refs =
        items.stream()
            .map(item -> new QuestionVersionRef(item.questionId(), item.version()))
            .toList();
    try {
      return snapshots.publishedConcepts(tenant, publicationId, refs).stream()
          .collect(
              Collectors.toMap(
                  PublishedQuestionConcepts::questionId,
                  question ->
                      question.concepts().stream()
                          .map(QuestionRevisionConcept::conceptId)
                          .collect(Collectors.toUnmodifiableSet())));
    } catch (QuestionAccessDeniedException exception) {
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
    }
  }
}
