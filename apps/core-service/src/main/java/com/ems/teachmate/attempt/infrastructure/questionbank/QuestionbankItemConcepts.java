package com.ems.teachmate.attempt.infrastructure.questionbank;

import com.ems.teachmate.attempt.application.port.in.ScoredAttemptEvidence.Concept;
import com.ems.teachmate.attempt.application.port.out.AttemptItemConcepts;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.ItemResult;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.application.query.PublishedQuestionConcepts;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class QuestionbankItemConcepts implements AttemptItemConcepts {
  private final QuestionSnapshotUseCase questions;

  @Override
  public Map<UUID, List<Concept>> forSubmittedAttempt(
      Attempt attempt, List<ItemResult> items, String correlationId) {
    TenantContext scope =
        new TenantContext(attempt.workspaceId(), attempt.studentId(), correlationId);
    List<QuestionVersionRef> refs =
        items.stream()
            .map(item -> new QuestionVersionRef(item.questionId(), item.questionVersion()))
            .toList();
    try {
      return questions
          .publishedConceptsForAttempt(scope, attempt.publicationId(), attempt.id(), refs)
          .stream()
          .collect(
              Collectors.toMap(
                  PublishedQuestionConcepts::questionId,
                  pinned ->
                      pinned.concepts().stream()
                          .map(
                              c ->
                                  new Concept(
                                      c.conceptId(), c.name(), c.subjectName(), c.primary()))
                          .toList()));
    } catch (QuestionAccessDeniedException | QuestionNotFoundException failure) {
      throw new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE, failure);
    }
  }
}
