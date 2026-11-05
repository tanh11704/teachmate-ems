package com.ems.teachmate.assessment.domain.model;

import static com.ems.teachmate.assessment.domain.model.QuestionExposureStats.ExposureOutcome.*;
import static com.ems.teachmate.assessment.domain.model.RepetitionPolicy.RepetitionMode.*;
import static com.ems.teachmate.assessment.domain.model.RepetitionSelection.ExclusionReason.*;
import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import java.time.*;
import java.util.*;
import java.util.stream.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

class RepetitionPolicyTests {
  private final Instant now = Instant.parse("2026-10-28T00:00:00Z");
  private final UUID unseen = UUID.randomUUID();
  private final UUID incorrect = UUID.randomUUID();
  private final UUID correct = UUID.randomUUID();
  private final List<UUID> candidates = List.of(correct, unseen, incorrect);

  private Map<UUID, QuestionExposureStats> history() {
    return Map.of(
        incorrect,
        new QuestionExposureStats(incorrect, 2, now.minus(Duration.ofDays(14)), INCORRECT),
        correct,
        new QuestionExposureStats(correct, 1, now.minus(Duration.ofDays(20)), CORRECT));
  }

  static Stream<Arguments> invalidPolicies() {
    return Stream.of(
        Arguments.of(null, null, null, null, "mode"),
        Arguments.of(MIXED, null, null, null, "unseenPercent"),
        Arguments.of(MIXED, 0, null, null, "unseenPercent"),
        Arguments.of(MIXED, 100, null, null, "unseenPercent"),
        Arguments.of(ALLOW_REPEAT, 50, null, null, "unseenPercent"),
        Arguments.of(UNSEEN_ONLY, null, 0, null, "minReuseIntervalDays"),
        Arguments.of(UNSEEN_ONLY, null, null, 1, "maxExposuresPerStudent"),
        Arguments.of(ALLOW_REPEAT, null, -1, null, "minReuseIntervalDays"),
        Arguments.of(ALLOW_REPEAT, null, 366, null, "minReuseIntervalDays"),
        Arguments.of(ALLOW_REPEAT, null, null, 0, "maxExposuresPerStudent"),
        Arguments.of(ALLOW_REPEAT, null, null, 101, "maxExposuresPerStudent"));
  }

  @ParameterizedTest
  @MethodSource("invalidPolicies")
  void validatesExactField(
      RepetitionPolicy.RepetitionMode mode,
      Integer percent,
      Integer days,
      Integer max,
      String field) {
    assertThatThrownBy(() -> new RepetitionPolicy(mode, percent, days, max))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> {
              assertThat(exception.field()).isEqualTo("repetition." + field);
              assertThat(exception.code()).isEqualTo("INVALID_ASSESSMENT_POLICY");
            });
  }

  @Test
  void unseenOnlyReportsShortfallWithoutTakingSeenQuestions() {
    RepetitionSelection result =
        new RepetitionPolicy(UNSEEN_ONLY, null, null, null).select(candidates, 3, history(), now);
    assertThat(result.selected())
        .extracting(RepetitionSelection.SelectedQuestion::questionId)
        .containsExactly(unseen);
    assertThat(result.shortfall()).isEqualTo(2);
    assertThat(result.excluded()).containsEntry(ALREADY_SEEN, 2);
    assertThat(result.satisfied()).isFalse();
  }

  @Test
  void incorrectRequiresLatestGradedOutcomeAndNoFallback() {
    RepetitionPolicy policy = new RepetitionPolicy(PREVIOUSLY_INCORRECT, null, null, null);
    assertThat(policy.select(candidates, 3, history(), now).selected())
        .extracting(RepetitionSelection.SelectedQuestion::questionId)
        .containsExactly(incorrect);
    assertThat(policy.select(candidates, 3, Map.of(), now).shortfall()).isEqualTo(3);
    Map<UUID, QuestionExposureStats> ungraded =
        Map.of(incorrect, new QuestionExposureStats(incorrect, 1, now, null));
    assertThat(policy.select(List.of(incorrect), 1, ungraded, now).selected()).isEmpty();
  }

  @Test
  void intervalUsesRollingUtcDaysWithExactBoundaryAndZero() {
    RepetitionPolicy policy = new RepetitionPolicy(ALLOW_REPEAT, null, 14, null);
    assertThat(policy.select(List.of(incorrect), 1, history(), now).satisfied()).isTrue();
    assertThat(policy.select(List.of(incorrect), 1, history(), now.minusNanos(1)).excluded())
        .containsEntry(WITHIN_REUSE_INTERVAL, 1);
    assertThat(
            new RepetitionPolicy(ALLOW_REPEAT, null, 0, null)
                .select(
                    List.of(incorrect),
                    1,
                    Map.of(incorrect, new QuestionExposureStats(incorrect, 1, now, INCORRECT)),
                    now)
                .satisfied())
        .isTrue();
    new RepetitionPolicy(ALLOW_REPEAT, null, 365, 100);
  }

  @Test
  void capIncludesBoundaryAndNullDoesNotBypassMode() {
    assertThat(
            new RepetitionPolicy(ALLOW_REPEAT, null, null, 2)
                .select(candidates, 3, history(), now)
                .excluded())
        .containsEntry(EXPOSURE_LIMIT_REACHED, 1);
    assertThat(RepetitionPolicy.allowRepeat().select(candidates, 3, history(), now).satisfied())
        .isTrue();
  }

  @Test
  void mixedTargetsSevenAndThreeAndRetainsCandidateOrder() {
    List<UUID> ids = IntStream.range(0, 14).mapToObj(index -> UUID.randomUUID()).toList();
    Map<UUID, QuestionExposureStats> stats = new HashMap<>();
    for (int index = 0; index < 4; index++)
      stats.put(ids.get(index), new QuestionExposureStats(ids.get(index), 1, now, INCORRECT));
    RepetitionPolicy policy = new RepetitionPolicy(MIXED, 70, null, null);
    RepetitionSelection selected = policy.select(ids, 10, stats, now);
    assertThat(selected.selected())
        .extracting(RepetitionSelection.SelectedQuestion::questionId)
        .containsExactlyElementsOf(
            Stream.concat(ids.subList(0, 3).stream(), ids.subList(4, 11).stream()).toList());
    assertThat(selected.targetUnseenCount()).isEqualTo(7);
    assertThat(selected.ratioAdjusted()).isFalse();
    assertThat(policy.select(ids, 10, stats, now)).isEqualTo(selected);
  }

  @Test
  void mixedBackfillsBothDirectionsButNeverUsesIneligibleItems() {
    RepetitionPolicy policy = new RepetitionPolicy(MIXED, 70, null, null);
    RepetitionSelection moreUnseen = policy.select(candidates, 2, Map.of(), now);
    assertThat(moreUnseen.satisfied()).isTrue();
    assertThat(moreUnseen.ratioAdjusted()).isTrue();
    Map<UUID, QuestionExposureStats> allIncorrect = new HashMap<>();
    for (UUID id : candidates)
      allIncorrect.put(id, new QuestionExposureStats(id, 1, now, INCORRECT));
    RepetitionSelection moreIncorrect = policy.select(candidates, 2, allIncorrect, now);
    assertThat(moreIncorrect.satisfied()).isTrue();
    assertThat(moreIncorrect.ratioAdjusted()).isTrue();
    RepetitionSelection shortfall =
        new RepetitionPolicy(MIXED, 70, 1, null).select(candidates, 3, history(), now);
    assertThat(shortfall.shortfall()).isEqualTo(1);
    assertThat(shortfall.selected())
        .extracting(RepetitionSelection.SelectedQuestion::questionId)
        .doesNotContain(correct);
    RepetitionSelection constrained =
        new RepetitionPolicy(MIXED, 70, null, 1).select(candidates, 3, allIncorrect, now);
    assertThat(constrained.selected()).isEmpty();
    assertThat(constrained.shortfall()).isEqualTo(3);
  }

  @Test
  void validatesCandidatesAndRequestedCountAndAllowsEmptyPool() {
    assertInvalid(null, 1, "candidateQuestionIds");
    assertInvalid(Arrays.asList(unseen, null), 1, "candidateQuestionIds");
    assertInvalid(List.of(unseen, unseen), 1, "candidateQuestionIds");
    assertInvalid(List.of(unseen), 0, "requestedCount");
    assertThat(RepetitionPolicy.allowRepeat().select(List.of(), 2, Map.of(), now).shortfall())
        .isEqualTo(2);
    assertThat(
            RepetitionPolicy.allowRepeat()
                .select(candidates, 1, Map.of(), now)
                .selected()
                .getFirst()
                .questionId())
        .isEqualTo(correct);
  }

  private void assertInvalid(List<UUID> ids, int count, String field) {
    assertThatThrownBy(() -> RepetitionPolicy.allowRepeat().select(ids, count, Map.of(), now))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> assertThat(exception.field()).isEqualTo(field));
  }
}
