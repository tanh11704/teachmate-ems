package com.ems.teachmate.assessment.domain.model;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.assessment.domain.model.BlueprintSelector.*;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class BlueprintSelectorTests {
  private final BlueprintSelector selector = new BlueprintSelector();
  private final List<CandidateRef> pool =
      IntStream.rangeClosed(1, 6).mapToObj(i -> new CandidateRef(new UUID(0, i), 1)).toList();

  private BlueprintCell cell(int count) {
    return new BlueprintCell(new UUID(0, 100), BlueprintLevel.NHAN_BIET, count);
  }

  @Test
  void stableSeedAndCallerOrderWithGoldenOrder() {
    List<BlueprintCell> cells = List.of(cell(4));
    Selection selection = selector.select(cells, List.of(pool), 42);
    assertThat(selection).isEqualTo(selector.select(cells, List.of(pool), 42));
    List<CandidateRef> reversed = new ArrayList<>(pool);
    Collections.reverse(reversed);
    assertThat(selector.select(cells, List.of(reversed), 42)).isEqualTo(selection);
    assertThat(selector.select(cells, List.of(pool), 43)).isNotEqualTo(selection);
    assertThat(
            selection.items().stream()
                .map(item -> item.ref().questionId().getLeastSignificantBits()))
        .containsExactly(3L, 5L, 2L, 6L);
  }

  @Test
  void overlapsAreConsumedInCellOrderAndCoverageIncludesOriginalAvailability() {
    Selection selection = selector.select(List.of(cell(6), cell(2)), List.of(pool, pool), 42);
    assertThat(selection.items()).hasSize(6);
    assertThat(selection.items().stream().map(item -> item.ref().questionId()).distinct())
        .hasSize(6);
    assertThat(selection.cells())
        .containsExactly(new CellCoverage(6, 6, 6, 0), new CellCoverage(2, 6, 0, 2));
    assertThat(selection.shortfall()).isEqualTo(2);
  }

  @Test
  void fingerprintIsCanonicalAndChangesWithCandidates() {
    List<BlueprintCell> cells = List.of(cell(4));
    String fingerprint = BlueprintSelector.fingerprint(1, 42, cells, List.of(pool));
    assertThat(fingerprint).matches("[a-f0-9]{64}");
    List<CandidateRef> reversed = new ArrayList<>(pool);
    Collections.reverse(reversed);
    assertThat(BlueprintSelector.fingerprint(1, 42, cells, List.of(reversed)))
        .isEqualTo(fingerprint);
    assertThat(BlueprintSelector.fingerprint(1, 42, cells, List.of(pool.subList(0, 5))))
        .isNotEqualTo(fingerprint);
    assertThat(BlueprintSelector.fingerprint(2, 42, cells, List.of(pool)))
        .isNotEqualTo(fingerprint);
    assertThat(BlueprintSelector.fingerprint(1, 43, cells, List.of(pool)))
        .isNotEqualTo(fingerprint);
  }
}
