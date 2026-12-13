package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.attempt.application.port.in.FinalizedItemResults;
import com.ems.teachmate.attempt.application.port.out.AttemptScoreStore;
import com.ems.teachmate.attempt.application.port.out.AttemptScoreStore.PublicationItemRow;
import com.ems.teachmate.attempt.application.port.out.LearningAnalyticsConsent;
import com.ems.teachmate.attempt.application.query.FinalizedItemResult;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class FinalizedItemResultService implements FinalizedItemResults {
  private final AttemptScoreStore scores;
  private final LearningAnalyticsConsent consent;

  @Override
  @Transactional(readOnly = true)
  public List<FinalizedItemResult> findLatestForPublication(
      UUID workspaceId, UUID assessmentId, UUID publicationId) {
    List<PublicationItemRow> rows =
        scores.latestItemResultsForPublication(workspaceId, assessmentId, publicationId);
    Map<UUID, Boolean> allowedByStudent = new HashMap<>();
    if (consent.enforcementActive()) {
      // Consent checks acquire transaction locks. Use the same student order across publications.
      rows.stream()
          .map(PublicationItemRow::studentId)
          .distinct()
          .sorted()
          .forEach(studentId -> allowedByStudent.put(studentId, consent.allowed(studentId)));
    }
    return rows.stream()
        .map(row -> toResult(row, allowedByStudent.getOrDefault(row.studentId(), true)))
        .toList();
  }

  private static FinalizedItemResult toResult(PublicationItemRow row, boolean allowed) {
    return new FinalizedItemResult(
        row.attemptId(),
        row.questionId(),
        row.questionVersion(),
        allowed ? row.selectedKey() : null,
        allowed ? row.statements() : Map.of(),
        row.outcome() == ItemOutcome.CORRECT,
        row.score(),
        row.maxScore(),
        allowed && row.outcome() != ItemOutcome.PENDING_MANUAL_REVIEW && row.score() != null,
        row.scoredAt(),
        row.scoreVersion());
  }
}
