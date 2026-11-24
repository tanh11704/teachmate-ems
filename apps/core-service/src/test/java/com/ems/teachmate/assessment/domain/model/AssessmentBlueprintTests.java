package com.ems.teachmate.assessment.domain.model;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.assessment.domain.exception.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class AssessmentBlueprintTests {
  private final UUID id = UUID.randomUUID(), workspace = UUID.randomUUID();

  private BlueprintCell cell(int count) {
    return new BlueprintCell(UUID.randomUUID(), BlueprintLevel.NHAN_BIET, count);
  }

  private AssessmentBlueprint blueprint(BigDecimal points, List<BlueprintCell> cells) {
    return new AssessmentBlueprint(id, workspace, 1, points, cells, AssessmentStatus.DRAFT);
  }

  @Test
  void validatesCellsAndPoints() {
    assertThatThrownBy(() -> blueprint(BigDecimal.ONE, List.of()))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () -> blueprint(BigDecimal.ONE, IntStream.range(0, 51).mapToObj(i -> cell(1)).toList()))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(() -> blueprint(BigDecimal.ONE, List.of(cell(101), cell(100))))
        .isInstanceOf(AssessmentPolicyException.class);
    for (int count : List.of(0, 201))
      assertThatThrownBy(() -> cell(count)).isInstanceOf(AssessmentPolicyException.class);
    for (String points : List.of("0", "-1", "100.01", "0.001"))
      assertThatThrownBy(() -> blueprint(new BigDecimal(points), List.of(cell(1))))
          .isInstanceOf(AssessmentPolicyException.class);
    assertThat(blueprint(new BigDecimal("0.01"), List.of(cell(200))).totalQuestionCount())
        .isEqualTo(200);
    assertThat(blueprint(new BigDecimal("100"), List.of(cell(1))).pointsPerItem())
        .isEqualTo(new BigDecimal("100.00"));
  }

  @Test
  void duplicatePairsHaveIndexedFields() {
    BlueprintCell first = cell(1);
    assertThatThrownBy(() -> blueprint(BigDecimal.ONE, List.of(first, first)))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            error -> {
              assertThat(error.error())
                  .isEqualTo(AssessmentPolicyError.ASSESSMENT_BLUEPRINT_DUPLICATE_CELL);
              assertThat(error.field()).isEqualTo("cells.1.conceptId");
            });
    assertThat(
            blueprint(
                    BigDecimal.ONE,
                    List.of(
                        first, new BlueprintCell(first.conceptId(), BlueprintLevel.VAN_DUNG, 2)))
                .totalQuestionCount())
        .isEqualTo(3);
  }

  @Test
  void savesAndReplaysWithoutChangingVersion() {
    AssessmentBlueprint empty = AssessmentBlueprint.empty(id, workspace, AssessmentStatus.DRAFT);
    List<BlueprintCell> cells = List.of(cell(2));
    AssessmentBlueprint.Revision saved = empty.revise(0, BigDecimal.ONE, cells);
    assertThat(saved.changed()).isTrue();
    assertThat(saved.blueprint().version()).isEqualTo(1);
    assertThat(saved.blueprint().revise(0, new BigDecimal("1.00"), cells).changed()).isFalse();
    for (int expected : List.of(-1, 0, 2, Integer.MAX_VALUE))
      assertThatThrownBy(() -> saved.blueprint().revise(expected, BigDecimal.TEN, cells))
          .isInstanceOfSatisfying(
              AssessmentPolicyException.class,
              error ->
                  assertThat(error.error())
                      .isEqualTo(AssessmentPolicyError.ASSESSMENT_BLUEPRINT_VERSION_CONFLICT));
    assertThatThrownBy(() -> saved.blueprint().cells().clear())
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void zeroVersionIsOnlyCreatedByEmptyFactoryAndPublishedCannotChange() {
    List<BlueprintCell> cells = List.of(cell(1));
    assertThatThrownBy(
            () ->
                new AssessmentBlueprint(
                    id, workspace, 0, BigDecimal.ONE, cells, AssessmentStatus.DRAFT))
        .isInstanceOf(AssessmentPolicyException.class);
    AssessmentBlueprint published =
        new AssessmentBlueprint(
            id, workspace, 1, BigDecimal.ONE, cells, AssessmentStatus.PUBLISHED);
    AssessmentBlueprint.Revision revision = published.revise(1, new BigDecimal("2"), cells);
    assertThat(revision.changed()).isTrue();
    assertThat(revision.blueprint().status()).isEqualTo(AssessmentStatus.PUBLISHED);
    assertThat(revision.blueprint().version()).isEqualTo(2);
  }
}
