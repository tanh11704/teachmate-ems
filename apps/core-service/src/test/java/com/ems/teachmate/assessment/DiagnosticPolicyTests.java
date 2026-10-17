package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.assessment.domain.*;
import java.time.Instant;
import java.util.*;
import java.util.stream.*;
import org.junit.jupiter.api.Test;

class DiagnosticPolicyTests {
  private Diagnostic diagnostic(int samples, List<String> concepts) {
    List<Diagnostic.Item> items =
        IntStream.range(0, samples)
            .mapToObj(
                i ->
                    new Diagnostic.Item(
                        UUID.randomUUID(),
                        "Câu " + i,
                        List.of("Hàm số"),
                        List.of(
                            new Diagnostic.Option("A", "Đúng"), new Diagnostic.Option("B", "Sai")),
                        "A"))
            .toList();
    return new Diagnostic(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "student@example.test",
        UUID.randomUUID(),
        "Toán",
        concepts,
        UUID.randomUUID(),
        Instant.now(),
        items,
        Map.of(),
        Instant.now(),
        null);
  }

  private Map<UUID, String> answers(Diagnostic diagnostic, String key) {
    return diagnostic.items().stream().collect(Collectors.toMap(Diagnostic.Item::id, i -> key));
  }

  @Test
  void noSubmissionMeansNoEvidenceAndNoInference() {
    Diagnostic diagnostic = diagnostic(1, List.of("Hàm số"));
    assertThat(diagnostic.evidence().getFirst().samples()).isZero();
    assertThat(diagnostic.evidence().getFirst().correct()).isZero();
    assertThat(diagnostic.evidence().getFirst().reviewQuestionIds()).isEmpty();
  }

  @Test
  void reportsOnlyObservedCountsAndReviewQuestionsWithinConfirmedScope() {
    Diagnostic diagnostic = diagnostic(2, List.of("Hàm số"));
    Diagnostic submitted = diagnostic.submit(answers(diagnostic, "B"), Instant.now());
    Diagnostic.Evidence evidence = submitted.evidence().getFirst();
    assertThat(evidence.samples()).isEqualTo(2);
    assertThat(evidence.correct()).isZero();
    assertThat(evidence.reviewQuestionIds())
        .containsExactlyElementsOf(diagnostic.items().stream().map(Diagnostic.Item::id).toList());
    assertThat(submitted.scopeConfirmedBy()).isEqualTo(diagnostic.scopeConfirmedBy());
    assertThat(submitted.scopeConfirmedAt()).isEqualTo(diagnostic.scopeConfirmedAt());
  }

  @Test
  void rejectsEmptyOrUncoveredScopeRatherThanCreatingAnEmptyDiagnostic() {
    assertThatThrownBy(() -> diagnostic(0, List.of("Hàm số")))
        .isInstanceOf(DiagnosticException.class);
    assertThatThrownBy(() -> diagnostic(1, List.of("Hàm số", "Phương trình")))
        .isInstanceOf(DiagnosticException.class);
    assertThatThrownBy(() -> diagnostic(1, List.of())).isInstanceOf(DiagnosticException.class);
  }

  @Test
  void rejectsMissingForeignAndInvalidAnswersAndRepeatedSubmission() {
    Diagnostic diagnostic = diagnostic(3, List.of("Hàm số"));
    assertThatThrownBy(() -> diagnostic.submit(Map.of(), Instant.now()))
        .isInstanceOf(DiagnosticException.class);
    assertThatThrownBy(() -> diagnostic.submit(answers(diagnostic, "Z"), Instant.now()))
        .isInstanceOf(DiagnosticException.class);
    Map<UUID, String> foreign = new HashMap<>(answers(diagnostic, "A"));
    foreign.remove(diagnostic.items().getFirst().id());
    foreign.put(UUID.randomUUID(), "A");
    assertThatThrownBy(() -> diagnostic.submit(foreign, Instant.now()))
        .isInstanceOf(DiagnosticException.class);
    Diagnostic completed = diagnostic.submit(answers(diagnostic, "A"), Instant.now());
    assertThatThrownBy(() -> completed.submit(answers(diagnostic, "B"), Instant.now()))
        .isInstanceOf(DiagnosticException.class);
  }
}
