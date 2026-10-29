package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.*;
import java.math.BigDecimal;
import java.util.*;

public record AssessmentComposition(
    UUID assessmentId,
    UUID workspaceId,
    int itemsVersion,
    List<AssessmentItem> items,
    AssessmentStatus status) {
  public static final int MAX_ITEMS = 200;

  public AssessmentComposition(
      UUID assessmentId, UUID workspaceId, int itemsVersion, List<AssessmentItem> items) {
    this(assessmentId, workspaceId, itemsVersion, items, AssessmentStatus.DRAFT);
  }

  public AssessmentComposition {
    if (assessmentId == null || workspaceId == null || itemsVersion < 0)
      throw new AssessmentPolicyException(AssessmentPolicyError.INVALID_ASSESSMENT_ITEMS, null);
    if (items == null || items.size() > MAX_ITEMS || items.stream().anyMatch(Objects::isNull))
      throw new AssessmentPolicyException(AssessmentPolicyError.INVALID_ASSESSMENT_ITEMS, "items");
    items = List.copyOf(items);
    Set<UUID> seen = new HashSet<>();
    for (int i = 0; i < items.size(); i++)
      if (!seen.add(items.get(i).questionId()))
        throw new AssessmentPolicyException(
            AssessmentPolicyError.ASSESSMENT_ITEM_DUPLICATE, "items." + i + ".questionId");
  }

  public int itemCount() {
    return items.size();
  }

  public BigDecimal totalPoints() {
    return items.stream()
        .map(AssessmentItem::points)
        .reduce(new BigDecimal("0.00"), BigDecimal::add);
  }

  public Revision replace(int expected, List<AssessmentItem> next) {
    if (status != AssessmentStatus.DRAFT)
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_NOT_EDITABLE, null);
    AssessmentComposition validated =
        new AssessmentComposition(assessmentId, workspaceId, itemsVersion, next, status);
    if (expected < 0 || expected == Integer.MAX_VALUE) throw conflict();
    if (itemsVersion == expected + 1 && items.equals(validated.items()))
      return new Revision(this, false);
    if (itemsVersion != expected) throw conflict();
    return new Revision(
        new AssessmentComposition(assessmentId, workspaceId, itemsVersion + 1, next, status), true);
  }

  public Set<AssessmentItem> added(List<AssessmentItem> next) {
    Set<AssessmentItem> added = new HashSet<>();
    for (AssessmentItem item : next)
      if (items.stream()
          .noneMatch(
              old ->
                  old.questionId().equals(item.questionId())
                      && old.questionVersion() == item.questionVersion())) added.add(item);
    return Set.copyOf(added);
  }

  private static AssessmentPolicyException conflict() {
    return new AssessmentPolicyException(
        AssessmentPolicyError.ASSESSMENT_ITEMS_VERSION_CONFLICT, "expectedItemsVersion");
  }

  public record Revision(AssessmentComposition composition, boolean changed) {}
}
