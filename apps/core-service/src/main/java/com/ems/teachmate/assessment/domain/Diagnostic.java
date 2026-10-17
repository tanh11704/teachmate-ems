package com.ems.teachmate.assessment.domain;

import java.time.Instant;
import java.util.*;

public record Diagnostic(
    UUID id,
    UUID workspaceId,
    UUID classroomId,
    UUID studentId,
    String studentEmail,
    UUID teacherId,
    String subject,
    List<String> concepts,
    UUID scopeConfirmedBy,
    Instant scopeConfirmedAt,
    List<Item> items,
    Map<UUID, String> answers,
    Instant createdAt,
    Instant completedAt) {
  public Diagnostic {
    concepts = List.copyOf(concepts);
    items = List.copyOf(items);
    answers = Map.copyOf(answers);
    validateScope(concepts, items);
  }

  private static void validateScope(List<String> concepts, List<Item> items) {
    if (concepts.isEmpty()
        || concepts.stream().anyMatch(String::isBlank)
        || items.isEmpty()
        || items.stream().map(Item::id).distinct().count() != items.size()
        || concepts.stream().anyMatch(c -> items.stream().noneMatch(i -> i.concepts().contains(c))))
      throw new DiagnosticException(
          "INVALID_DIAGNOSTIC_SCOPE",
          "Bài bổ sung phải có câu hỏi cho từng khái niệm đã xác nhận.");
  }

  public record Option(String key, String content) {}

  public record Item(
      UUID id, String content, List<String> concepts, List<Option> options, String correctKey) {
    public Item {
      concepts = List.copyOf(concepts);
      options = List.copyOf(options);
    }
  }

  // Observations from this assignment only, never a longitudinal mastery estimate.
  public record Evidence(String concept, int samples, int correct, List<UUID> reviewQuestionIds) {}

  public List<Evidence> evidence() {
    return concepts.stream()
        .map(
            concept -> {
              List<Item> observed =
                  items.stream()
                      .filter(i -> i.concepts().contains(concept) && answers.containsKey(i.id()))
                      .toList();
              int n = observed.size();
              long correct =
                  observed.stream().filter(i -> i.correctKey().equals(answers.get(i.id()))).count();
              return new Evidence(
                  concept,
                  n,
                  (int) correct,
                  observed.stream()
                      .filter(i -> !i.correctKey().equals(answers.get(i.id())))
                      .map(Item::id)
                      .toList());
            })
        .toList();
  }

  public Diagnostic submit(Map<UUID, String> submitted, Instant now) {
    if (completedAt != null)
      throw new DiagnosticException("DIAGNOSTIC_COMPLETED", "Bài chẩn đoán đã được nộp.");
    if (submitted == null
        || submitted.size() != items.size()
        || items.stream()
            .anyMatch(
                i ->
                    !submitted.containsKey(i.id())
                        || i.options().stream()
                            .noneMatch(o -> o.key().equals(submitted.get(i.id())))))
      throw new DiagnosticException(
          "INVALID_DIAGNOSTIC_ANSWERS", "Vui lòng trả lời đầy đủ bằng các lựa chọn hợp lệ.");
    return new Diagnostic(
        id,
        workspaceId,
        classroomId,
        studentId,
        studentEmail,
        teacherId,
        subject,
        concepts,
        scopeConfirmedBy,
        scopeConfirmedAt,
        items,
        submitted,
        createdAt,
        now);
  }
}
