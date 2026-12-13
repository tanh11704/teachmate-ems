package com.ems.teachmate.assessment.domain.service;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.assessment.domain.model.FinalizedItemResponse;
import com.ems.teachmate.assessment.domain.model.ItemAnalysisQuestion;
import com.ems.teachmate.assessment.domain.model.ItemAnalysisQuestion.Kind;
import com.ems.teachmate.assessment.domain.model.ItemAnalysisQuestion.Option;
import com.ems.teachmate.assessment.domain.service.ItemAnalysis.Flag;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class ItemAnalysisTests {
  private static final Instant FINALIZED = Instant.parse("2026-11-15T03:00:00Z");
  private final ItemAnalysisQuestion choice =
      new ItemAnalysisQuestion(
          UUID.randomUUID(),
          2,
          "Câu hỏi",
          Kind.MULTIPLE_CHOICE,
          List.of(new Option("A", "Một"), new Option("B", "Hai"), new Option("C", "Ba")));
  private final ItemAnalysisQuestion statements =
      new ItemAnalysisQuestion(
          UUID.randomUUID(),
          2,
          "Mệnh đề",
          Kind.TRUE_FALSE,
          List.of(new Option("S1", "Phát biểu 1")));

  @Test
  void countsPinnedChoicesAndCalculatesCorrectedItemRestCorrelation() {
    List<FinalizedItemResponse> rows = new ArrayList<>();
    for (int index = 0; index < 40; index++) {
      UUID attempt = UUID.randomUUID();
      boolean correct = index < 30;
      String option = correct ? "A" : index == 39 ? null : "B";
      rows.add(response(attempt, choice, option, Map.of(), correct, true, 1));
      rows.add(
          response(
              attempt,
              statements,
              null,
              index == 39 ? Map.of() : Map.of("S1", !correct),
              !correct,
              true,
              1));
    }
    ItemAnalysis.Result report = ItemAnalysis.calculate(List.of(choice, statements), rows, 30);
    assertThat(report.attemptSampleSize()).isEqualTo(40);
    ItemAnalysis.Item analyzed = report.items().getFirst();
    assertThat(analyzed.question()).isEqualTo(choice);
    assertThat(analyzed.correctRate()).isEqualTo(0.75);
    assertThat(analyzed.discrimination()).isCloseTo(-1, within(1e-9));
    assertThat(analyzed.sampleSize()).isEqualTo(40);
    assertThat(analyzed.discriminationSampleSize()).isEqualTo(40);
    assertThat(analyzed.flags()).isEmpty();
    assertThat(analyzed.distribution().choices())
        .extracting(ItemAnalysis.Choice::count)
        .containsExactly(30, 9, 0);
    assertThat(analyzed.distribution().omittedCount()).isEqualTo(1);
    ItemAnalysis.Statement statement = report.items().get(1).distribution().statements().getFirst();
    assertThat(statement.trueCount()).isEqualTo(9);
    assertThat(statement.falseCount()).isEqualTo(30);
    assertThat(statement.omittedCount()).isEqualTo(1);
  }

  @Test
  void usesOnlyLatestEligibleRevisionOfPinnedQuestionAndFlagsSmallExtremeSample() {
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    UUID otherVersion = UUID.randomUUID();
    ItemAnalysisQuestion newer =
        new ItemAnalysisQuestion(choice.questionId(), 3, "Mới", choice.kind(), choice.options());
    FinalizedItemResponse correction = response(first, choice, "B", Map.of(), false, true, 4);
    List<FinalizedItemResponse> rows =
        List.of(
            correction,
            response(first, choice, "A", Map.of(), true, true, 1),
            correction,
            response(second, choice, "A", Map.of(), true, true, 1),
            response(second, choice, "A", Map.of(), true, false, 2),
            response(otherVersion, newer, "A", Map.of(), true, true, 5));

    ItemAnalysis.Result report = ItemAnalysis.calculate(List.of(choice), rows, 30);

    assertThat(report.attemptSampleSize()).isEqualTo(1);
    ItemAnalysis.Item item = report.items().getFirst();
    assertThat(item.confidence()).isEqualTo(ItemAnalysis.Confidence.INSUFFICIENT_DATA);
    assertThat(item.flags())
        .containsExactly(Flag.SMALL_SAMPLE, Flag.EXTREME_SCORES, Flag.NO_REST_ITEMS);
    assertThat(item.correctRate()).isNull();
    assertThat(item.discrimination()).isNull();
    assertThat(item.distribution().choices())
        .extracting(ItemAnalysis.Choice::count)
        .containsExactly(0, 1, 0);
  }

  @Test
  void withholdsDiscriminationWhenRestScoresAreConstantOrCohortIsIncomplete() {
    List<FinalizedItemResponse> rows = new ArrayList<>();
    for (int index = 0; index < 31; index++) {
      UUID attempt = UUID.randomUUID();
      rows.add(response(attempt, choice, "A", Map.of(), index % 2 == 0, true, 1));
      if (index != 30)
        rows.add(response(attempt, statements, null, Map.of("S1", true), true, true, 1));
    }
    ItemAnalysis.Item item =
        ItemAnalysis.calculate(List.of(choice, statements), rows, 30).items().getFirst();
    assertThat(item.sampleSize()).isEqualTo(31);
    assertThat(item.discriminationSampleSize()).isEqualTo(30);
    assertThat(item.discrimination()).isNull();
    assertThat(item.confidence()).isEqualTo(ItemAnalysis.Confidence.LIMITED);
    assertThat(item.flags()).containsExactly(Flag.NO_SCORE_VARIATION);

    ItemAnalysis.Item insufficient =
        ItemAnalysis.calculate(List.of(choice, statements), rows, 31).items().getFirst();
    assertThat(insufficient.flags()).containsExactly(Flag.SMALL_DISCRIMINATION_SAMPLE);
    assertThat(insufficient.discrimination()).isNull();
  }

  private static FinalizedItemResponse response(
      UUID attempt,
      ItemAnalysisQuestion question,
      String option,
      Map<String, Boolean> statements,
      boolean correct,
      boolean eligible,
      long version) {
    return new FinalizedItemResponse(
        attempt,
        question.questionId(),
        question.questionVersion(),
        option,
        statements,
        correct,
        correct ? BigDecimal.ONE : BigDecimal.ZERO,
        BigDecimal.ONE,
        eligible,
        FINALIZED,
        version);
  }
}
