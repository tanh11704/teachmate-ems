package com.ems.teachmate.assessment.infrastructure.results;

import com.ems.teachmate.assessment.application.port.out.ItemResponseSource;
import com.ems.teachmate.assessment.domain.model.FinalizedItemResponse;
import com.ems.teachmate.attempt.application.port.in.FinalizedItemResults;
import com.ems.teachmate.attempt.application.query.FinalizedItemResult;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class AttemptItemResponseSource implements ItemResponseSource {
  private final FinalizedItemResults results;

  @Override
  public Optional<List<FinalizedItemResponse>> findFinalized(
      UUID workspaceId, UUID assessmentId, UUID publicationId) {
    return Optional.of(
        results.findLatestForPublication(workspaceId, assessmentId, publicationId).stream()
            .map(AttemptItemResponseSource::toResponse)
            .toList());
  }

  private static FinalizedItemResponse toResponse(FinalizedItemResult row) {
    return new FinalizedItemResponse(
        row.attemptId(),
        row.questionId(),
        row.questionVersion(),
        row.choiceKey(),
        row.statements(),
        row.correct(),
        row.score(),
        row.maxScore(),
        row.eligible(),
        row.finalizedAt(),
        row.scoreVersion());
  }
}
