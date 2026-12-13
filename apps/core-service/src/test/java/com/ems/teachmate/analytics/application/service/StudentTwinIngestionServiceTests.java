package com.ems.teachmate.analytics.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.ems.teachmate.analytics.application.port.out.StudentTwinStore;
import com.ems.teachmate.analytics.domain.model.*;
import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.attempt.application.port.in.ScoredAttemptEvidence;
import com.ems.teachmate.attempt.application.port.in.ScoredAttemptEvidence.*;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

class StudentTwinIngestionServiceTests {
  private static final Instant NOW = Instant.parse("2026-12-13T08:00:00Z");
  private final TwinScope scope =
      new TwinScope(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
  private final UUID attempt = UUID.randomUUID();
  private final UUID event = UUID.randomUUID();
  private final UUID concept = UUID.randomUUID();
  private final UUID otherConcept = UUID.randomUUID();
  private final List<ConceptEvidence> inserted = new ArrayList<>();
  private final ScoredAttemptEvidence source = mock(ScoredAttemptEvidence.class);
  private final StudentTwinStore store = mock(StudentTwinStore.class);
  private final MaturityPolicy policy = MaturityPolicy.unconfigured("d13-unconfigured");
  private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
  private final StudentTwinIngestionService ingestion =
      new StudentTwinIngestionService(
          source, store, () -> policy, Clock.fixed(NOW, ZoneOffset.UTC), transactions);

  @BeforeEach
  void setupStore() {
    when(store.hasEvidence(eq(scope), eq(attempt), eq(1))).thenAnswer(call -> !inserted.isEmpty());
    when(store.insertEvidence(anyList()))
        .thenAnswer(
            call -> {
              List<ConceptEvidence> rows = call.getArgument(0);
              inserted.addAll(rows);
              return rows.stream().map(ConceptEvidence::conceptId).collect(Collectors.toSet());
            });
  }

  @ParameterizedTest
  @EnumSource(AssessmentType.class)
  void everyTypeCountsWithExactPartialScoreAndPinnedConcepts(AssessmentType type) {
    stub(
        type,
        ScoringStatus.GRADED,
        new Item(
            UUID.randomUUID(),
            2,
            ItemOutcome.PARTIALLY_CORRECT,
            true,
            new BigDecimal("0.5"),
            BigDecimal.ONE,
            List.of(
                new Concept(concept, "Phân số", "Toán", true),
                new Concept(otherConcept, "Số thập phân", "Toán", false))));
    when(store.latestStates(eq(scope), any())).thenReturn(Map.of());
    when(store.evidenceFor(eq(scope), any())).thenAnswer(call -> List.copyOf(inserted));
    ingest();
    ingest();
    ingestion.ingest(UUID.randomUUID(), scope.workspaceId(), attempt, 1, "test");

    assertThat(inserted)
        .hasSize(2)
        .allSatisfy(
            evidence -> {
              assertThat(evidence.sourceType().name()).isEqualTo(type.name());
              assertThat(evidence.earnedScore()).isEqualByComparingTo("0.5");
              assertThat(evidence.quality()).isEqualTo(EvidenceQuality.VALID);
              assertThat(evidence.policyVersion()).isEqualTo(policy.version());
            });
    for (UUID id : Set.of(concept, otherConcept)) {
      verify(store)
          .appendState(
              scope,
              new ConceptTwinState(
                  id,
                  policy.version(),
                  new ConceptTwinState.Estimate(Maturity.INSUFFICIENT_DATA, 1, 1, null),
                  NOW,
                  NOW,
                  attempt));
    }
  }

  @Test
  void storesPendingEvidenceEvenWhenAllItemsWaitForManualReview() {
    stub(
        AssessmentType.HOMEWORK,
        ScoringStatus.PENDING_MANUAL_REVIEW,
        new Item(
            UUID.randomUUID(),
            1,
            ItemOutcome.PENDING_MANUAL_REVIEW,
            false,
            null,
            BigDecimal.ONE,
            List.of(new Concept(concept, "Phân số", "Toán", true))));
    when(store.evidenceFor(eq(scope), any())).thenAnswer(call -> List.copyOf(inserted));
    ingest();
    assertThat(inserted)
        .singleElement()
        .satisfies(
            evidence -> {
              assertThat(evidence.pendingReviewCount()).isEqualTo(1);
              assertThat(evidence.answeredCount()).isZero();
              assertThat(evidence.unansweredCount()).isEqualTo(1);
              assertThat(evidence.quality()).isEqualTo(EvidenceQuality.PENDING_MANUAL_REVIEW);
              assertThat(evidence.earnedScore()).isZero();
            });
    verify(store)
        .appendState(
            scope,
            new ConceptTwinState(
                concept,
                policy.version(),
                new ConceptTwinState.Estimate(Maturity.NEW, 0, 0, null),
                NOW,
                NOW,
                attempt));
  }

  @Test
  void missingAttemptIsIgnored() {
    ingest();
    verifyNoInteractions(store);
  }

  @Test
  void reconciliationRollsBackOnlyFailedRecordAndContinuesToTheNextPage() {
    String correlation = "student-twin-reconciliation";
    ScoredRef bad = new ScoredRef(scope.workspaceId(), UUID.randomUUID(), 1, NOW);
    ScoredRef good = new ScoredRef(scope.workspaceId(), attempt, 1, NOW);
    TransactionStatus failed = mock(TransactionStatus.class);
    TransactionStatus successful = mock(TransactionStatus.class);
    when(transactions.getTransaction(any())).thenReturn(failed, successful);
    when(source.scoredAfter(null, 1)).thenReturn(List.of(bad));
    when(source.scoredAfter(bad, 1)).thenReturn(List.of(good));
    when(source.scoredAfter(good, 1)).thenReturn(List.of());
    when(source.load(bad.workspaceId(), bad.attemptId(), bad.scoreVersion(), correlation))
        .thenThrow(new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE));
    when(source.load(good.workspaceId(), good.attemptId(), good.scoreVersion(), correlation))
        .thenReturn(
            Optional.of(
                new Evidence(
                    scope.workspaceId(),
                    attempt,
                    scope.studentId(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    scope.classroomId(),
                    "STANDARD",
                    AssessmentType.QUIZ,
                    1,
                    ScoringStatus.GRADED,
                    NOW,
                    NOW,
                    List.of(
                        new Item(
                            UUID.randomUUID(),
                            1,
                            ItemOutcome.CORRECT,
                            true,
                            BigDecimal.ONE,
                            BigDecimal.ONE,
                            List.of(new Concept(concept, "Phân số", "Toán", true)))))));
    when(store.evidenceFor(eq(scope), any())).thenAnswer(call -> List.copyOf(inserted));

    ingestion.reconcile(1);

    verify(transactions).rollback(failed);
    verify(transactions).commit(successful);
    verify(source).scoredAfter(good, 1);
    assertThat(inserted)
        .singleElement()
        .satisfies(row -> assertThat(row.attemptId()).isEqualTo(attempt));
    verify(store).appendState(eq(scope), any());
  }

  private void stub(AssessmentType type, ScoringStatus scoringStatus, Item item) {
    when(source.load(scope.workspaceId(), attempt, 1, "test"))
        .thenReturn(
            Optional.of(
                new Evidence(
                    scope.workspaceId(),
                    attempt,
                    scope.studentId(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    scope.classroomId(),
                    "STANDARD",
                    type,
                    1,
                    scoringStatus,
                    NOW,
                    NOW,
                    List.of(item))));
  }

  private void ingest() {
    ingestion.ingest(event, scope.workspaceId(), attempt, 1, "test");
  }
}
