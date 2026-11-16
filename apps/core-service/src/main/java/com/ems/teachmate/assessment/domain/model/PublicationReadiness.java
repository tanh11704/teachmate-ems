package com.ems.teachmate.assessment.domain.model;

import static com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode.*;
import static com.ems.teachmate.assessment.domain.model.PublicationBlocker.Code.*;

import java.time.Instant;
import java.util.*;

/** Pure publication gate. No question content or answer keys enter this evaluator. */
public final class PublicationReadiness {
  private PublicationReadiness() {}

  public enum Eligibility {
    ELIGIBLE,
    NOT_FOUND,
    NOT_READY,
    LICENSE_REQUIRED,
    VERSION_OUTDATED
  }

  public record ItemCheck(Eligibility eligibility) {}

  public record BlueprintFacts(
      int blueprintVersion,
      boolean incomplete,
      int generationBlueprintVersion,
      Integer resultItemsVersion) {}

  public record Readiness(
      List<PublicationBlocker> blockers, List<PolicyWarning> warnings, boolean publishable) {
    public Readiness {
      blockers = List.copyOf(blockers);
      warnings = List.copyOf(warnings);
    }
  }

  public static Readiness evaluate(
      Assessment assessment,
      AssessmentComposition composition,
      List<ItemCheck> checks,
      BlueprintFacts blueprint,
      AssessmentPublication previous,
      boolean previousHasAttempts,
      Instant now) {
    List<PublicationBlocker> blockers = new ArrayList<>();
    if (composition.items().isEmpty()) add(blockers, ASSESSMENT_HAS_NO_ITEMS, "items");
    for (int i = 0; i < composition.itemCount(); i++) {
      Eligibility eligibility =
          i < checks.size() && checks.get(i) != null && checks.get(i).eligibility() != null
              ? checks.get(i).eligibility()
              : Eligibility.NOT_FOUND;
      PublicationBlocker.Code code =
          switch (eligibility) {
            case ELIGIBLE -> null;
            case NOT_FOUND -> ITEM_NOT_FOUND;
            case NOT_READY -> ITEM_NOT_READY;
            case LICENSE_REQUIRED -> ITEM_LICENSE_REQUIRED;
            case VERSION_OUTDATED -> ITEM_VERSION_OUTDATED;
          };
      if (code != null)
        add(
            blockers,
            code,
            "items." + i + (code == ITEM_VERSION_OUTDATED ? ".questionVersion" : ".questionId"));
    }
    AssessmentPolicy policy = assessment.policySnapshot().policy();
    if (policy.availability(now) == PolicyAvailability.CLOSED)
      add(blockers, WINDOW_ALREADY_CLOSED, "policy.closesAt");
    if (assessment.type() == AssessmentType.MOCK
        && policy.feedbackDetailLevel() == AssessmentPolicy.FeedbackDetailLevel.FULL_EXPLANATION
        && policy.feedbackReleaseMode() != AFTER_WINDOW_CLOSE)
      add(blockers, MOCK_FULL_FEEDBACK_BEFORE_CLOSE, "policy.feedbackDetailLevel");
    if (previous != null && previousHasAttempts) {
      AssessmentPolicy old = previous.policySnapshot().policy();
      // MANUAL_RELEASE is allowed, but its feedback gate always waits for closesAt.
      if (policy.feedbackReleaseMode() == AFTER_FINAL_SUBMISSION
          && old.feedbackReleaseMode() != AFTER_FINAL_SUBMISSION)
        add(blockers, FEEDBACK_FROZEN, "policy.feedbackReleaseMode");
      if (policy.feedbackDetailLevel().ordinal() > old.feedbackDetailLevel().ordinal())
        add(blockers, FEEDBACK_FROZEN, "policy.feedbackDetailLevel");
    }
    if (blueprint != null && blueprint.blueprintVersion() > 0) {
      if (blueprint.incomplete()) add(blockers, BLUEPRINT_GENERATION_INCOMPLETE, "blueprint");
      if (blueprint.blueprintVersion() != blueprint.generationBlueprintVersion())
        add(blockers, BLUEPRINT_OUTDATED, "blueprint");
      if (!Objects.equals(blueprint.resultItemsVersion(), composition.itemsVersion()))
        add(blockers, ITEMS_CHANGED_AFTER_GENERATION, "blueprint");
    }
    List<PolicyWarning> warnings =
        PolicyWarning.evaluate(policy, now).stream()
            .filter(warning -> warning != PolicyWarning.WINDOW_ALREADY_CLOSED)
            .toList();
    return new Readiness(blockers, warnings, blockers.isEmpty());
  }

  private static void add(
      List<PublicationBlocker> blockers, PublicationBlocker.Code code, String field) {
    blockers.add(new PublicationBlocker(code, field));
  }
}
