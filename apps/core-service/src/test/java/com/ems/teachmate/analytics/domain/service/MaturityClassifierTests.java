package com.ems.teachmate.analytics.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.analytics.domain.model.*;
import com.ems.teachmate.analytics.domain.model.ConceptTwinState.Estimate;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MaturityClassifierTests {
  private static final Instant NOW = Instant.parse("2026-12-13T08:00:00Z");
  private static final MaturityPolicy TEST_POLICY_NOT_D13 =
      new MaturityPolicy("test-only", true, 2, 2, 3, 3, Duration.ofDays(7));
  private static final MaturityPolicy UNCONFIGURED =
      MaturityPolicy.unconfigured("d13-unconfigured");
  private final TwinScope scope =
      new TwinScope(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
  private final UUID concept = UUID.randomUUID();

  @Test
  void noEvidenceIsNewAndOneLowScoreOnlySuppliesEvidence() {
    assertThat(classify(TEST_POLICY_NOT_D13)).isEqualTo(new Estimate(Maturity.NEW, 0, 0, null));
    ConceptEvidence quiz =
        row(UUID.randomUUID(), 1, EvidenceSource.QUIZ, EvidenceQuality.VALID, NOW, "0.00");
    assertThat(classify(TEST_POLICY_NOT_D13, quiz))
        .isEqualTo(new Estimate(Maturity.INSUFFICIENT_DATA, 1, 2, null));
  }

  @Test
  void fourQuizzesWithUnconfiguredPolicyNeverExposeMastery() {
    List<ConceptEvidence> quizzes =
        java.util.stream.IntStream.range(0, 4)
            .mapToObj(
                i ->
                    row(
                        UUID.randomUUID(),
                        1,
                        EvidenceSource.QUIZ,
                        EvidenceQuality.VALID,
                        NOW,
                        "1.00"))
            .toList();
    assertThat(MaturityClassifier.classify(quizzes, UNCONFIGURED, NOW))
        .isEqualTo(new Estimate(Maturity.INSUFFICIENT_DATA, 4, 8, null));
  }

  @Test
  void reachesBothThresholdsWithoutDiagnosticAndUsesExactPartialScores() {
    UUID attempt = UUID.randomUUID();
    ConceptEvidence pending =
        row(attempt, 1, EvidenceSource.QUIZ, EvidenceQuality.PENDING_MANUAL_REVIEW, NOW, "0");
    ConceptEvidence quiz = row(attempt, 2, EvidenceSource.QUIZ, EvidenceQuality.VALID, NOW, "0.50");
    ConceptEvidence homework =
        row(UUID.randomUUID(), 1, EvidenceSource.HOMEWORK, EvidenceQuality.VALID, NOW, "1.50");
    ConceptEvidence mock =
        row(UUID.randomUUID(), 1, EvidenceSource.MOCK, EvidenceQuality.VALID, NOW, "1.00");

    assertThat(classify(TEST_POLICY_NOT_D13, pending))
        .isEqualTo(new Estimate(Maturity.NEW, 0, 0, null));
    assertThat(classify(TEST_POLICY_NOT_D13, quiz, pending, homework))
        .isEqualTo(new Estimate(Maturity.EMERGING, 2, 4, new BigDecimal("0.5000")));
    assertThat(classify(TEST_POLICY_NOT_D13, quiz, pending, homework, mock))
        .isEqualTo(new Estimate(Maturity.ESTABLISHED, 3, 6, new BigDecimal("0.5000")));

    ConceptEvidence newerPending =
        row(attempt, 3, EvidenceSource.QUIZ, EvidenceQuality.PENDING_MANUAL_REVIEW, NOW, "0");
    assertThat(classify(TEST_POLICY_NOT_D13, quiz, newerPending, homework).attemptCount())
        .isEqualTo(1);
  }

  @Test
  void agesOutValidEvidenceIndependentlyOfOtherConcepts() {
    ConceptEvidence old =
        row(
            UUID.randomUUID(),
            1,
            EvidenceSource.MOCK,
            EvidenceQuality.VALID,
            NOW.minus(TEST_POLICY_NOT_D13.maxEvidenceAge()).minusSeconds(1),
            "2.00");
    assertThat(classify(TEST_POLICY_NOT_D13, old))
        .isEqualTo(new Estimate(Maturity.INSUFFICIENT_DATA, 0, 0, null));
    assertThat(classify(TEST_POLICY_NOT_D13).maturity()).isEqualTo(Maturity.NEW);
  }

  private Estimate classify(MaturityPolicy policy, ConceptEvidence... evidence) {
    return MaturityClassifier.classify(List.of(evidence), policy, NOW);
  }

  private ConceptEvidence row(
      UUID attempt,
      int version,
      EvidenceSource source,
      EvidenceQuality quality,
      Instant observed,
      String earned) {
    return new ConceptEvidence(
        scope,
        concept,
        "Phân số",
        "Toán",
        attempt,
        version,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        source,
        "STANDARD",
        2,
        1,
        1,
        quality == EvidenceQuality.VALID ? 0 : 1,
        new BigDecimal(earned),
        new BigDecimal("2.00"),
        quality,
        observed,
        NOW,
        null,
        UNCONFIGURED.version());
  }
}
