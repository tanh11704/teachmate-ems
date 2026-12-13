package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptScore;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface AttemptScoreStore {
  Optional<AttemptScore> latest(UUID workspaceId, UUID attemptId);

  boolean insertIfAbsent(Attempt attempt, AttemptScore score);

  void insertNextVersion(Attempt attempt, AttemptScore score);

  List<SubmittedAttemptRow> submittedForAssignment(UUID workspaceId, UUID assignmentId);

  List<PublicationItemRow> latestItemResultsForPublication(
      UUID workspaceId, UUID assessmentId, UUID publicationId);

  record PublicationItemRow(
      UUID attemptId,
      UUID studentId,
      UUID questionId,
      int questionVersion,
      QuestionType type,
      String selectedKey,
      Map<String, Boolean> statements,
      ItemOutcome outcome,
      BigDecimal score,
      BigDecimal maxScore,
      int scoreVersion,
      Instant scoredAt) {}

  List<ScoredRef> scoredAfter(ScoredRef after, int limit);

  record ScoredRef(UUID workspaceId, UUID attemptId, int scoreVersion, Instant scoredAt) {}

  record SubmittedAttemptRow(
      UUID attemptId,
      UUID studentId,
      int attemptNumber,
      Instant submittedAt,
      ScoringStatus scoringStatus,
      BigDecimal autoScore,
      BigDecimal maxScore) {}
}
