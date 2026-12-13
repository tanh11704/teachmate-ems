package com.ems.teachmate.assessment.infrastructure.results;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ems.teachmate.assessment.domain.model.FinalizedItemResponse;
import com.ems.teachmate.attempt.application.port.in.FinalizedItemResults;
import com.ems.teachmate.attempt.application.query.FinalizedItemResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AttemptItemResponseSourceTests {
  private final UUID workspaceId = UUID.randomUUID();
  private final UUID assessmentId = UUID.randomUUID();
  private final UUID publicationId = UUID.randomUUID();
  private final FinalizedItemResults results = mock(FinalizedItemResults.class);
  private final AttemptItemResponseSource source = new AttemptItemResponseSource(results);

  @Test
  void emptyAttemptResultsStillMeanConnected() {
    when(results.findLatestForPublication(workspaceId, assessmentId, publicationId))
        .thenReturn(List.of());

    assertThat(source.findFinalized(workspaceId, assessmentId, publicationId)).contains(List.of());
  }

  @Test
  void mapsEveryFieldAndRetainsIneligibleRevisions() {
    UUID attemptId = UUID.randomUUID();
    UUID choiceId = UUID.randomUUID();
    UUID statementsId = UUID.randomUUID();
    UUID pendingId = UUID.randomUUID();
    Instant finalizedAt = Instant.parse("2026-12-13T08:00:00Z");
    BigDecimal maxScore = new BigDecimal("2.00");
    BigDecimal partialScore = new BigDecimal("0.50");
    Map<String, Boolean> statements = Map.of("A", true, "B", false);
    when(results.findLatestForPublication(workspaceId, assessmentId, publicationId))
        .thenReturn(
            List.of(
                new FinalizedItemResult(
                    attemptId,
                    choiceId,
                    3,
                    "B",
                    Map.of(),
                    true,
                    maxScore,
                    maxScore,
                    true,
                    finalizedAt,
                    2),
                new FinalizedItemResult(
                    attemptId,
                    statementsId,
                    4,
                    null,
                    statements,
                    false,
                    partialScore,
                    maxScore,
                    true,
                    finalizedAt,
                    2),
                new FinalizedItemResult(
                    attemptId,
                    pendingId,
                    5,
                    null,
                    Map.of(),
                    false,
                    null,
                    maxScore,
                    false,
                    finalizedAt,
                    2)));

    assertThat(source.findFinalized(workspaceId, assessmentId, publicationId))
        .contains(
            List.of(
                new FinalizedItemResponse(
                    attemptId,
                    choiceId,
                    3,
                    "B",
                    Map.of(),
                    true,
                    maxScore,
                    maxScore,
                    true,
                    finalizedAt,
                    2L),
                new FinalizedItemResponse(
                    attemptId,
                    statementsId,
                    4,
                    null,
                    statements,
                    false,
                    partialScore,
                    maxScore,
                    true,
                    finalizedAt,
                    2L),
                new FinalizedItemResponse(
                    attemptId,
                    pendingId,
                    5,
                    null,
                    Map.of(),
                    false,
                    null,
                    maxScore,
                    false,
                    finalizedAt,
                    2L)));
  }
}
