package com.ems.teachmate.assessment.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DiagnosticScopeCoverageTests {
  @Test
  void countsEachQuestionOncePerMatchingConcept() {
    UUID first = UUID.randomUUID(), second = UUID.randomUUID();
    DiagnosticScopeCoverage coverage =
        DiagnosticScopeCoverage.of(
            List.of(first, second),
            Map.of(UUID.randomUUID(), Set.of(first, second), UUID.randomUUID(), Set.of(first)));

    assertThat(coverage.questionCountByConcept()).containsEntry(first, 2).containsEntry(second, 1);
    assertThat(coverage.questionCount()).isEqualTo(2);
    assertThat(coverage.outOfScopeQuestionCount()).isZero();
    assertThat(coverage.uncoveredConceptIds()).isEmpty();
    assertThat(coverage.empty()).isFalse();
  }

  @Test
  void preservesConfirmedOrderAndCountsOnlyQuestionsWithNoMatchAsOutOfScope() {
    UUID first = UUID.randomUUID(), covered = UUID.randomUUID(), last = UUID.randomUUID();
    UUID outside = UUID.randomUUID();
    DiagnosticScopeCoverage coverage =
        DiagnosticScopeCoverage.of(
            List.of(first, covered, last),
            Map.of(
                UUID.randomUUID(), Set.of(covered, outside),
                UUID.randomUUID(), Set.of(outside),
                UUID.randomUUID(), Set.of()));

    assertThat(coverage.questionCountByConcept().keySet()).containsExactly(first, covered, last);
    assertThat(coverage.uncoveredConceptIds()).containsExactly(first, last);
    assertThat(coverage.questionCountByConcept()).containsEntry(covered, 1);
    assertThat(coverage.questionCount()).isEqualTo(3);
    assertThat(coverage.outOfScopeQuestionCount()).isEqualTo(2);
    assertThat(coverage.empty()).isFalse();
  }

  @Test
  void rejectsScopeWithNoOverlappingQuestions() {
    UUID confirmed = UUID.randomUUID();
    DiagnosticScopeCoverage coverage =
        DiagnosticScopeCoverage.of(
            List.of(confirmed), Map.of(UUID.randomUUID(), Set.of(UUID.randomUUID())));

    assertThat(coverage.uncoveredConceptIds()).containsExactly(confirmed);
    assertThat(coverage.outOfScopeQuestionCount()).isEqualTo(1);
    assertThat(coverage.empty()).isTrue();
    assertThat(DiagnosticScopeCoverage.of(List.of(confirmed), Map.of()).empty()).isTrue();
  }
}
