package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.QuestionExposureStats.ExposureOutcome;
import com.ems.teachmate.assessment.domain.model.RepetitionSelection.*;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

public record RepetitionPolicy(
    RepetitionMode mode,
    Integer unseenPercent,
    Integer minReuseIntervalDays,
    Integer maxExposuresPerStudent) {
  public enum RepetitionMode {
    UNSEEN_ONLY,
    PREVIOUSLY_INCORRECT,
    ALLOW_REPEAT,
    MIXED
  }

  public RepetitionPolicy {
    if (mode == null) invalid("repetition.mode");
    if (mode == RepetitionMode.MIXED) {
      if (unseenPercent == null || unseenPercent < 1 || unseenPercent > 99)
        invalid("repetition.unseenPercent");
    } else if (unseenPercent != null) invalid("repetition.unseenPercent");
    if (minReuseIntervalDays != null
        && (minReuseIntervalDays < 0
            || minReuseIntervalDays > 365
            || mode == RepetitionMode.UNSEEN_ONLY)) invalid("repetition.minReuseIntervalDays");
    if (maxExposuresPerStudent != null
        && (maxExposuresPerStudent < 1
            || maxExposuresPerStudent > 100
            || mode == RepetitionMode.UNSEEN_ONLY)) invalid("repetition.maxExposuresPerStudent");
  }

  public static RepetitionPolicy allowRepeat() {
    return new RepetitionPolicy(RepetitionMode.ALLOW_REPEAT, null, null, null);
  }

  public static void validateCandidates(List<UUID> candidates, int requestedCount) {
    if (requestedCount < 1) invalid("requestedCount");
    if (candidates == null
        || candidates.stream().anyMatch(Objects::isNull)
        || new HashSet<>(candidates).size() != candidates.size()) invalid("candidateQuestionIds");
  }

  /** Caller order is authoritative. Only MIXED may back-fill, using eligible items only. */
  public RepetitionSelection select(
      List<UUID> orderedCandidates,
      int requestedCount,
      Map<UUID, QuestionExposureStats> history,
      Instant now) {
    validateCandidates(orderedCandidates, requestedCount);
    List<SelectedQuestion> eligible = new ArrayList<>();
    Map<ExclusionReason, Integer> excluded = new EnumMap<>(ExclusionReason.class);
    for (UUID questionId : orderedCandidates) {
      QuestionExposureStats stats = history.get(questionId);
      boolean seen = stats != null && stats.exposureCount() > 0;
      ExclusionReason exclusion = exclusion(stats, seen, now);
      if (exclusion != null) excluded.merge(exclusion, 1, Integer::sum);
      else
        eligible.add(
            new SelectedQuestion(
                questionId,
                !seen
                    ? SelectionReason.UNSEEN
                    : mode == RepetitionMode.ALLOW_REPEAT
                        ? SelectionReason.REPEAT_ALLOWED
                        : SelectionReason.PREVIOUSLY_INCORRECT));
    }
    if (mode != RepetitionMode.MIXED) {
      List<SelectedQuestion> selected =
          eligible.subList(0, Math.min(requestedCount, eligible.size()));
      return new RepetitionSelection(
          requestedCount, selected, excluded, requestedCount - selected.size(), 0, false);
    }
    int unseenTarget = (int) (((long) requestedCount * unseenPercent + 50) / 100);
    int repeatTarget = requestedCount - unseenTarget;
    Set<UUID> picked = new HashSet<>();
    int unseen = 0;
    int repeated = 0;
    for (SelectedQuestion item : eligible) {
      if (item.reason() == SelectionReason.UNSEEN && unseen < unseenTarget) {
        picked.add(item.questionId());
        unseen++;
      } else if (item.reason() == SelectionReason.PREVIOUSLY_INCORRECT && repeated < repeatTarget) {
        picked.add(item.questionId());
        repeated++;
      }
    }
    boolean ratioAdjusted = false;
    for (SelectedQuestion item : eligible) {
      if (picked.size() >= requestedCount) break;
      if (picked.add(item.questionId())) ratioAdjusted = true;
    }
    List<SelectedQuestion> selected =
        eligible.stream().filter(item -> picked.contains(item.questionId())).toList();
    return new RepetitionSelection(
        requestedCount,
        selected,
        excluded,
        requestedCount - selected.size(),
        unseenTarget,
        ratioAdjusted);
  }

  private ExclusionReason exclusion(QuestionExposureStats stats, boolean seen, Instant now) {
    if (mode == RepetitionMode.UNSEEN_ONLY && seen) return ExclusionReason.ALREADY_SEEN;
    if ((mode == RepetitionMode.PREVIOUSLY_INCORRECT || mode == RepetitionMode.MIXED && seen)
        && (!seen || stats.lastOutcome() != ExposureOutcome.INCORRECT))
      return ExclusionReason.NOT_PREVIOUSLY_INCORRECT;
    if (seen) {
      if (minReuseIntervalDays != null
          && stats.lastExposedAt().plus(Duration.ofDays(minReuseIntervalDays)).isAfter(now))
        return ExclusionReason.WITHIN_REUSE_INTERVAL;
      if (maxExposuresPerStudent != null && stats.exposureCount() >= maxExposuresPerStudent)
        return ExclusionReason.EXPOSURE_LIMIT_REACHED;
    }
    return null;
  }

  private static void invalid(String field) {
    throw new AssessmentPolicyException(AssessmentPolicyError.INVALID_ASSESSMENT_POLICY, field);
  }
}
