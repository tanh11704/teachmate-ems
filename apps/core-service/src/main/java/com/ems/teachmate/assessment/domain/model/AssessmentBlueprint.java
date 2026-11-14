package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.*;
import java.math.BigDecimal;
import java.util.*;

public final class AssessmentBlueprint {
  private final UUID assessmentId;
  private final UUID workspaceId;
  private final int version;
  private final BigDecimal pointsPerItem;
  private final List<BlueprintCell> cells;
  private final AssessmentStatus status;

  public AssessmentBlueprint(
      UUID assessmentId,
      UUID workspaceId,
      int version,
      BigDecimal pointsPerItem,
      List<BlueprintCell> cells,
      AssessmentStatus status) {
    this(assessmentId, workspaceId, version, pointsPerItem, cells, status, false);
  }

  private AssessmentBlueprint(
      UUID assessmentId,
      UUID workspaceId,
      int version,
      BigDecimal pointsPerItem,
      List<BlueprintCell> cells,
      AssessmentStatus status,
      boolean empty) {
    if (assessmentId == null
        || workspaceId == null
        || status == null
        || (empty ? version != 0 : version < 1)) throw invalid(null);
    if (pointsPerItem == null
        || pointsPerItem.signum() <= 0
        || pointsPerItem.compareTo(new BigDecimal("100")) > 0
        || pointsPerItem.scale() > 2) throw invalid("pointsPerItem");
    if (cells == null
        || cells.size() > 50
        || (empty ? !cells.isEmpty() : cells.isEmpty())
        || cells.stream().anyMatch(Objects::isNull)
        || cells.stream().mapToInt(BlueprintCell::questionCount).sum()
            > AssessmentComposition.MAX_ITEMS) throw invalid("cells");
    Set<String> seen = new HashSet<>();
    for (int i = 0; i < cells.size(); i++) {
      BlueprintCell cell = cells.get(i);
      if (!seen.add(cell.conceptId() + ":" + cell.level().name()))
        throw new AssessmentPolicyException(
            AssessmentPolicyError.ASSESSMENT_BLUEPRINT_DUPLICATE_CELL, "cells." + i + ".conceptId");
    }
    this.assessmentId = assessmentId;
    this.workspaceId = workspaceId;
    this.version = version;
    this.pointsPerItem = pointsPerItem.setScale(2);
    this.cells = List.copyOf(cells);
    this.status = status;
  }

  public static AssessmentBlueprint empty(
      UUID assessmentId, UUID workspaceId, AssessmentStatus status) {
    return new AssessmentBlueprint(
        assessmentId, workspaceId, 0, BigDecimal.ONE, List.of(), status, true);
  }

  public UUID assessmentId() {
    return assessmentId;
  }

  public UUID workspaceId() {
    return workspaceId;
  }

  public int version() {
    return version;
  }

  public BigDecimal pointsPerItem() {
    return pointsPerItem;
  }

  public List<BlueprintCell> cells() {
    return cells;
  }

  public AssessmentStatus status() {
    return status;
  }

  public int totalQuestionCount() {
    return cells.stream().mapToInt(BlueprintCell::questionCount).sum();
  }

  public Revision revise(int expected, BigDecimal points, List<BlueprintCell> next) {
    if (status != AssessmentStatus.DRAFT)
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_NOT_EDITABLE, null);
    AssessmentBlueprint validated =
        new AssessmentBlueprint(
            assessmentId, workspaceId, Math.max(1, version), points, next, status);
    if (expected < 0 || expected == Integer.MAX_VALUE) throw conflict();
    if (version == expected + 1
        && pointsPerItem.equals(validated.pointsPerItem())
        && cells.equals(validated.cells())) return new Revision(this, false);
    if (version != expected) throw conflict();
    return new Revision(
        new AssessmentBlueprint(assessmentId, workspaceId, version + 1, points, next, status),
        true);
  }

  private static AssessmentPolicyException invalid(String field) {
    return new AssessmentPolicyException(AssessmentPolicyError.INVALID_ASSESSMENT_BLUEPRINT, field);
  }

  private static AssessmentPolicyException conflict() {
    return new AssessmentPolicyException(
        AssessmentPolicyError.ASSESSMENT_BLUEPRINT_VERSION_CONFLICT, "expectedBlueprintVersion");
  }

  public record Revision(AssessmentBlueprint blueprint, boolean changed) {}
}
