package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.assessment.domain.model.BlueprintLevel;
import java.time.Instant;
import java.util.*;

public record BlueprintGeneration(
    UUID id,
    UUID workspaceId,
    UUID assessmentId,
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
    List<Cell> cells,
    List<Item> items) {
  public BlueprintGeneration {
    cells = List.copyOf(cells);
    items = List.copyOf(items);
  }

  public record Cell(
      int position,
      UUID conceptId,
      BlueprintLevel level,
      int requested,
      int available,
      int selected,
      int shortfall) {}

  public record Item(int position, int cellPosition, UUID questionId, int questionVersion) {}
}
