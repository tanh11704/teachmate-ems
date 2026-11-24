package com.ems.teachmate.assessment.domain.model;

import static com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel.*;
import static com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode.*;
import static com.ems.teachmate.assessment.domain.model.PublicationBlocker.Code.*;
import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class PublicationReadinessTests {
  private static final Instant NOW = Instant.parse("2026-11-16T08:00:00Z");
  private final UUID workspace = UUID.randomUUID();
  private final UUID id = UUID.randomUUID();
  private final UUID actor = UUID.randomUUID();
  private final AssessmentItem item = new AssessmentItem(UUID.randomUUID(), 1, BigDecimal.ONE);

  private Assessment assessment(
      AssessmentType type,
      AssessmentPolicy.FeedbackReleaseMode mode,
      AssessmentPolicy.FeedbackDetailLevel detail,
      Instant closesAt) {
    return Assessment.draft(
        id,
        workspace,
        "Đề",
        type,
        new AssessmentPolicy(
            7200,
            2,
            mode,
            detail,
            false,
            false,
            NOW.minusSeconds(60),
            closesAt,
            0,
            RepetitionPolicy.allowRepeat()),
        actor,
        NOW);
  }

  private PublicationReadiness.Readiness evaluate(
      Assessment assessment,
      List<AssessmentItem> items,
      List<PublicationReadiness.ItemCheck> checks,
      PublicationReadiness.BlueprintFacts blueprint,
      AssessmentPublication previous,
      boolean attempts) {
    return PublicationReadiness.evaluate(
        assessment,
        new AssessmentComposition(id, workspace, 1, items),
        checks,
        blueprint,
        previous,
        attempts,
        NOW);
  }

  private List<PublicationReadiness.ItemCheck> eligible() {
    return List.of(new PublicationReadiness.ItemCheck(PublicationReadiness.Eligibility.ELIGIBLE));
  }

  @Test
  void validatesItemsAndFailsClosedForMissingChecks() {
    Assessment assessment =
        assessment(AssessmentType.QUIZ, AFTER_WINDOW_CLOSE, SCORE_ONLY, NOW.plusSeconds(60));
    assertThat(evaluate(assessment, List.of(), List.of(), null, null, false).blockers())
        .contains(new PublicationBlocker(ASSESSMENT_HAS_NO_ITEMS, "items"));
    for (PublicationReadiness.Eligibility eligibility : PublicationReadiness.Eligibility.values()) {
      PublicationReadiness.Readiness result =
          evaluate(
              assessment,
              List.of(item),
              List.of(new PublicationReadiness.ItemCheck(eligibility)),
              null,
              null,
              false);
      assertThat(result.publishable())
          .isEqualTo(eligibility == PublicationReadiness.Eligibility.ELIGIBLE);
      if (eligibility != PublicationReadiness.Eligibility.ELIGIBLE)
        assertThat(result.blockers())
            .containsExactly(
                new PublicationBlocker(
                    PublicationBlocker.Code.valueOf("ITEM_" + eligibility.name()),
                    eligibility == PublicationReadiness.Eligibility.VERSION_OUTDATED
                        ? "items.0.questionVersion"
                        : "items.0.questionId"));
    }
    assertThat(evaluate(assessment, List.of(item), List.of(), null, null, false).blockers())
        .contains(new PublicationBlocker(ITEM_NOT_FOUND, "items.0.questionId"));
  }

  @Test
  void closedWindowBlocksButDurationOnlyWarns() {
    Assessment open =
        assessment(AssessmentType.QUIZ, AFTER_WINDOW_CLOSE, SCORE_ONLY, NOW.plusSeconds(60));
    assertThat(evaluate(open, List.of(item), eligible(), null, null, false).warnings())
        .contains(PolicyWarning.DURATION_EXCEEDS_WINDOW);
    Assessment closed = assessment(AssessmentType.QUIZ, AFTER_WINDOW_CLOSE, SCORE_ONLY, NOW);
    PublicationReadiness.Readiness result =
        evaluate(closed, List.of(item), eligible(), null, null, false);
    assertThat(result.blockers())
        .contains(new PublicationBlocker(WINDOW_ALREADY_CLOSED, "policy.closesAt"));
    assertThat(result.warnings()).doesNotContain(PolicyWarning.WINDOW_ALREADY_CLOSED);
  }

  @Test
  void mockFullExplanationRequiresWindowCloseIncludingManual() {
    for (AssessmentPolicy.FeedbackReleaseMode mode :
        AssessmentPolicy.FeedbackReleaseMode.values()) {
      Assessment mock =
          assessment(AssessmentType.MOCK, mode, FULL_EXPLANATION, NOW.plusSeconds(60));
      assertThat(evaluate(mock, List.of(item), eligible(), null, null, false).publishable())
          .isEqualTo(mode == AFTER_WINDOW_CLOSE);
    }
    Assessment diagnostic =
        assessment(
            AssessmentType.DIAGNOSTIC, MANUAL_RELEASE, FULL_EXPLANATION, NOW.plusSeconds(60));
    assertThat(evaluate(diagnostic, List.of(item), eligible(), null, null, false).publishable())
        .isTrue();
  }

  @Test
  void attemptsFreezeEarlierAutomaticReleaseAndHigherDetail() {
    Assessment old =
        assessment(AssessmentType.QUIZ, AFTER_WINDOW_CLOSE, SCORE_ONLY, NOW.plusSeconds(60));
    AssessmentPublication publication =
        new AssessmentPublication(
            UUID.randomUUID(),
            workspace,
            id,
            1,
            old.policySnapshot(),
            1,
            old.title(),
            old.type(),
            List.of(item),
            null,
            null,
            List.of(),
            actor,
            NOW);
    Assessment next =
        assessment(
            AssessmentType.QUIZ, AFTER_FINAL_SUBMISSION, FULL_EXPLANATION, NOW.plusSeconds(60));
    assertThat(evaluate(next, List.of(item), eligible(), null, publication, true).blockers())
        .containsExactly(
            new PublicationBlocker(FEEDBACK_FROZEN, "policy.feedbackReleaseMode"),
            new PublicationBlocker(FEEDBACK_FROZEN, "policy.feedbackDetailLevel"));
    assertThat(evaluate(next, List.of(item), eligible(), null, publication, false).publishable())
        .isTrue();
    Assessment manual =
        assessment(AssessmentType.QUIZ, MANUAL_RELEASE, SCORE_ONLY, NOW.plusSeconds(60));
    assertThat(evaluate(manual, List.of(item), eligible(), null, publication, true).publishable())
        .isTrue();
  }

  @Test
  void blueprintHandoffBlocksIncompleteOutdatedAndEditedGeneration() {
    Assessment assessment =
        assessment(AssessmentType.QUIZ, AFTER_WINDOW_CLOSE, SCORE_ONLY, NOW.plusSeconds(60));
    assertThat(
            evaluate(
                    assessment,
                    List.of(item),
                    eligible(),
                    new PublicationReadiness.BlueprintFacts(2, true, 1, 0),
                    null,
                    false)
                .blockers())
        .containsExactly(
            new PublicationBlocker(BLUEPRINT_GENERATION_INCOMPLETE, "blueprint"),
            new PublicationBlocker(BLUEPRINT_OUTDATED, "blueprint"),
            new PublicationBlocker(ITEMS_CHANGED_AFTER_GENERATION, "blueprint"));
  }

  @Test
  void manualFeedbackCannotBeReleasedBeforeServerClose() {
    AssessmentPolicy policy =
        assessment(AssessmentType.QUIZ, MANUAL_RELEASE, SCORE_ONLY, NOW.plusSeconds(60))
            .policySnapshot()
            .policy();
    FeedbackFacts facts = new FeedbackFacts(NOW, NOW, NOW);
    assertThatThrownBy(() -> policy.requireFeedback(NOW, facts))
        .hasMessage("FEEDBACK_NOT_AVAILABLE");
    assertThat(policy.requireFeedback(NOW.plusSeconds(60), facts)).isEqualTo(SCORE_ONLY);
  }
}
