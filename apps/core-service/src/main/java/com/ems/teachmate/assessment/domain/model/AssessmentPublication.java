package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/** A publication owns immutable policy and item references; its ID is the question pin key. */
public record AssessmentPublication(
    UUID id,
    UUID workspaceId,
    UUID assessmentId,
    int revisionNumber,
    PolicySnapshot policySnapshot,
    int itemsVersion,
    String title,
    AssessmentType type,
    List<AssessmentItem> items,
    Integer blueprintVersion,
    UUID generationId,
    List<PolicyWarning> warnings,
    UUID publishedBy,
    Instant publishedAt) {
  public AssessmentPublication {
    if (id == null
        || workspaceId == null
        || assessmentId == null
        || revisionNumber < 1
        || policySnapshot == null
        || !workspaceId.equals(policySnapshot.workspaceId())
        || !assessmentId.equals(policySnapshot.assessmentId())
        || itemsVersion < 1
        || title == null
        || title.isBlank()
        || title.length() > 160
        || type == null
        || publishedBy == null
        || publishedAt == null
        || warnings == null
        || items == null
        || items.isEmpty()
        || items.size() > 200
        || (blueprintVersion != null && blueprintVersion < 1)
        || ((blueprintVersion == null) != (generationId == null))) {
      throw new AssessmentPolicyException(AssessmentPolicyError.INVALID_ASSESSMENT_POLICY, null);
    }
    AssessmentComposition composition =
        new AssessmentComposition(assessmentId, workspaceId, itemsVersion, items);
    items = composition.items();
    warnings = List.copyOf(warnings);
  }

  public int itemCount() {
    return items.size();
  }

  public BigDecimal totalPoints() {
    return items.stream()
        .map(AssessmentItem::points)
        .reduce(new BigDecimal("0.00"), BigDecimal::add);
  }

  public boolean matchesRequest(UUID assessment, int policyVersion, int requestedItemsVersion) {
    return assessmentId.equals(assessment)
        && policySnapshot.version() == policyVersion
        && itemsVersion == requestedItemsVersion;
  }
}
