package com.ems.teachmate.assessment.domain.model;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.assessment.domain.exception.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class AssessmentCompositionTests {
  private final UUID id = UUID.randomUUID(), ws = UUID.randomUUID();

  private AssessmentItem item(String points) {
    return new AssessmentItem(UUID.randomUUID(), 1, new BigDecimal(points));
  }

  @Test
  void totalsAndImmutableItems() {
    AssessmentComposition composition =
        new AssessmentComposition(id, ws, 0, List.of(item("1.25"), item("2")));
    assertThat(composition.itemCount()).isEqualTo(2);
    assertThat(composition.totalPoints()).isEqualTo(new BigDecimal("3.25"));
    assertThatThrownBy(() -> composition.items().clear())
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void duplicatesAcrossVersionsAndLimits() {
    AssessmentItem first = item("1");
    assertThatThrownBy(
            () ->
                new AssessmentComposition(
                    id,
                    ws,
                    0,
                    List.of(first, new AssessmentItem(first.questionId(), 2, first.points()))))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            e -> {
              assertThat(e.error()).isEqualTo(AssessmentPolicyError.ASSESSMENT_ITEM_DUPLICATE);
              assertThat(e.field()).isEqualTo("items.1.questionId");
            });
    assertThatThrownBy(
            () ->
                new AssessmentComposition(
                    id, ws, 0, IntStream.range(0, 201).mapToObj(i -> item("1")).toList()))
        .isInstanceOf(AssessmentPolicyException.class);
    for (String points : List.of("0", "100.01", "0.001", "-1"))
      assertThatThrownBy(() -> item(points)).isInstanceOf(AssessmentPolicyException.class);
    assertThat(item("0.01").points()).isEqualTo(new BigDecimal("0.01"));
    assertThat(item("100").points()).isEqualTo(new BigDecimal("100.00"));
    assertThatThrownBy(() -> new AssessmentItem(null, 1, BigDecimal.ONE))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(() -> new AssessmentItem(id, 0, BigDecimal.ONE))
        .isInstanceOf(AssessmentPolicyException.class);
  }

  @Test
  void replayConflictAndNewReferencesIgnorePoints() {
    AssessmentItem first = item("1");
    AssessmentComposition initial = new AssessmentComposition(id, ws, 0, List.of());
    AssessmentComposition.Revision saved = initial.replace(0, List.of(first));
    assertThat(saved.changed()).isTrue();
    assertThat(saved.composition().itemsVersion()).isEqualTo(1);
    assertThat(saved.composition().replace(0, List.of(first)).changed()).isFalse();
    for (int expected : List.of(0, 2, Integer.MAX_VALUE, -1))
      assertThatThrownBy(() -> saved.composition().replace(expected, List.of()))
          .isInstanceOfSatisfying(
              AssessmentPolicyException.class,
              e ->
                  assertThat(e.error())
                      .isEqualTo(AssessmentPolicyError.ASSESSMENT_ITEMS_VERSION_CONFLICT));
    AssessmentItem newVersion = new AssessmentItem(first.questionId(), 2, first.points());
    assertThat(
            saved
                .composition()
                .added(List.of(new AssessmentItem(first.questionId(), 1, new BigDecimal("2")))))
        .isEmpty();
    assertThat(saved.composition().added(List.of(newVersion))).containsExactly(newVersion);
  }
}
