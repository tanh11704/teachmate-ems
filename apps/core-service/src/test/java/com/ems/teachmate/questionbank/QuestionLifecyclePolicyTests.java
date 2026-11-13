package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.questionbank.domain.exception.QuestionNotReadyException;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.questionbank.domain.service.*;
import java.time.Instant;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class QuestionLifecyclePolicyTests {
  static Stream<Arguments> transitions() {
    Set<String> privateAllowed = Set.of("DRAFT:READY", "READY:ARCHIVED");
    Set<String> reviewedAllowed =
        Set.of("DRAFT:REVIEW", "REVIEW:APPROVED", "REVIEW:DRAFT", "APPROVED:ARCHIVED");
    List<Arguments> cases = new ArrayList<>();
    for (QuestionVisibility visibility : QuestionVisibility.values()) {
      Set<String> allowed =
          switch (visibility) {
            case PRIVATE -> privateAllowed;
            case ORGANIZATION, PLATFORM -> reviewedAllowed;
            case LICENSED -> Set.of();
          };
      for (QuestionLifecycle from : QuestionLifecycle.values())
        for (QuestionLifecycle to : QuestionLifecycle.values())
          cases.add(Arguments.of(visibility, from, to, allowed.contains(from + ":" + to)));
    }
    return cases.stream();
  }

  @ParameterizedTest
  @MethodSource("transitions")
  void fullTransitionMatrix(
      QuestionVisibility visibility,
      QuestionLifecycle from,
      QuestionLifecycle to,
      boolean allowed) {
    assertThat(QuestionLifecyclePolicy.allows(visibility, from, to)).isEqualTo(allowed);
  }

  @Test
  void distributionAndPublicationUseOwnershipAwareStates() {
    for (QuestionVisibility visibility : QuestionVisibility.values()) {
      for (QuestionLifecycle lifecycle : QuestionLifecycle.values()) {
        Question question = question(visibility, lifecycle, "Toán", List.of("Hàm số"));
        boolean allowed =
            (visibility == QuestionVisibility.PRIVATE && lifecycle == QuestionLifecycle.READY)
                || ((visibility == QuestionVisibility.ORGANIZATION
                        || visibility == QuestionVisibility.PLATFORM)
                    && lifecycle == QuestionLifecycle.APPROVED);
        assertThat(question.distributable()).isEqualTo(allowed);
        if (allowed)
          assertThatCode(() -> question.requirePublishableVersion(1)).doesNotThrowAnyException();
        else
          assertThatThrownBy(() -> question.requirePublishableVersion(1))
              .isInstanceOf(QuestionNotReadyException.class);
      }
    }
  }

  @Test
  void readinessReportsJsonPointersAndAcceptsClassifiedMetadata() {
    for (String subject : Arrays.asList(null, " ", "Chưa phân loại", " chưa PHÂN LOẠI "))
      assertThat(
              QuestionReadinessPolicy.missingFields(
                  question(
                      QuestionVisibility.PRIVATE, QuestionLifecycle.DRAFT, subject, List.of())))
          .containsExactly("/subject", "/concepts");
    assertThat(
            QuestionReadinessPolicy.missingFields(
                question(
                    QuestionVisibility.PRIVATE,
                    QuestionLifecycle.DRAFT,
                    "Toán",
                    List.of("Hàm số"))))
        .containsExactly("/concepts");
    assertThat(
            QuestionReadinessPolicy.missingFields(
                question(QuestionVisibility.PRIVATE, QuestionLifecycle.DRAFT, "Toán", List.of())))
        .containsExactly("/concepts");
    assertThat(
            QuestionReadinessPolicy.missingFields(
                question(
                    QuestionVisibility.PRIVATE,
                    QuestionLifecycle.DRAFT,
                    "Toán",
                    List.of(),
                    List.of(new QuestionConceptMapping(UUID.randomUUID(), false)))))
        .isEmpty();
  }

  static Question question(
      QuestionVisibility visibility,
      QuestionLifecycle lifecycle,
      String subject,
      List<String> concepts) {
    return question(visibility, lifecycle, subject, concepts, List.of());
  }

  static Question question(
      QuestionVisibility visibility,
      QuestionLifecycle lifecycle,
      String subject,
      List<String> concepts,
      List<QuestionConceptMapping> mappings) {
    Instant now = Instant.now();
    return new Question(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "Nội dung",
        QuestionType.ESSAY,
        List.of(),
        null,
        null,
        "Hướng dẫn",
        subject,
        60,
        CognitiveLevel.NHAN_BIET,
        lifecycle,
        visibility,
        null,
        null,
        null,
        null,
        null,
        null,
        1,
        concepts,
        mappings,
        now,
        now);
  }
}
