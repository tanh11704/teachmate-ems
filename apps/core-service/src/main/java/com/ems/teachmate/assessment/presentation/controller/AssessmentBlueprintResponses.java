package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.assessment.domain.model.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

public final class AssessmentBlueprintResponses {
  private AssessmentBlueprintResponses() {}

  public record Concept(String name, String subjectName, String chapterName, String lessonName) {}

  public record Cell(
      int position,
      UUID conceptId,
      Concept concept,
      String cognitiveLevel,
      int questionCount,
      Integer availableCount) {}

  public record Coverage(
      int position,
      UUID conceptId,
      Concept concept,
      String cognitiveLevel,
      int requested,
      int available,
      int selected,
      int shortfall) {}

  public record Item(int position, int cellPosition, UUID questionId, int questionVersion) {}

  public record Generation(
      UUID id,
      int blueprintVersion,
      long seed,
      String seedSource,
      String algorithm,
      String status,
      int requestedCount,
      int selectedCount,
      int shortfall,
      String candidateFingerprint,
      int baseItemsVersion,
      Integer resultItemsVersion,
      UUID generatedBy,
      Instant generatedAt,
      List<Coverage> cells,
      List<Item> items) {}

  public record Blueprint(
      UUID assessmentId,
      int blueprintVersion,
      int itemsVersion,
      BigDecimal pointsPerItem,
      int totalQuestionCount,
      List<Cell> cells,
      Generation latestGeneration) {}

  public static Blueprint from(BlueprintView view) {
    AssessmentBlueprint blueprint = view.blueprint();
    List<Cell> cells = new ArrayList<>();
    for (int i = 0; i < blueprint.cells().size(); i++) {
      BlueprintCell cell = blueprint.cells().get(i);
      cells.add(
          new Cell(
              i + 1,
              cell.conceptId(),
              concept(view.labels().get(cell.conceptId())),
              cell.level().name(),
              cell.questionCount(),
              view.availableCounts().get(i)));
    }
    return new Blueprint(
        blueprint.assessmentId(),
        blueprint.version(),
        view.itemsVersion(),
        blueprint.pointsPerItem(),
        blueprint.totalQuestionCount(),
        cells,
        generation(view.latestGeneration(), view.labels()));
  }

  public static Generation generation(
      BlueprintGeneration generation, Map<UUID, ConceptLabel> labels) {
    if (generation == null) return null;
    return new Generation(
        generation.id(),
        generation.blueprintVersion(),
        generation.seed(),
        generation.seedSource(),
        generation.algorithm(),
        generation.status(),
        generation.requestedCount(),
        generation.selectedCount(),
        generation.shortfall(),
        generation.candidateFingerprint(),
        generation.baseItemsVersion(),
        generation.resultItemsVersion(),
        generation.generatedBy(),
        generation.generatedAt(),
        generation.cells().stream()
            .map(
                c ->
                    new Coverage(
                        c.position(),
                        c.conceptId(),
                        concept(labels.get(c.conceptId())),
                        c.level().name(),
                        c.requested(),
                        c.available(),
                        c.selected(),
                        c.shortfall()))
            .toList(),
        generation.items().stream()
            .map(i -> new Item(i.position(), i.cellPosition(), i.questionId(), i.questionVersion()))
            .toList());
  }

  private static Concept concept(ConceptLabel label) {
    return label == null
        ? null
        : new Concept(label.name(), label.subjectName(), label.chapterName(), label.lessonName());
  }
}
