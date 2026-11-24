package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.domain.model.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

public final class AssessmentPublicationResponses {
  private AssessmentPublicationResponses() {}

  public record Blocker(PublicationBlocker.Code code, String field, String message) {}

  public record Summary(
      UUID id,
      int revisionNumber,
      int policyVersion,
      int itemsVersion,
      UUID publishedBy,
      Instant publishedAt) {}

  public record Item(int position, UUID questionId, int questionVersion, BigDecimal points) {}

  public record Publication(
      UUID id,
      UUID assessmentId,
      int revisionNumber,
      String title,
      AssessmentType type,
      int policyVersion,
      AssessmentPolicyResponses.PolicyResponse policy,
      int itemsVersion,
      int itemCount,
      BigDecimal totalPoints,
      List<Item> items,
      List<PolicyWarning> warnings,
      UUID publishedBy,
      Instant publishedAt) {}

  public record Readiness(
      UUID assessmentId,
      int policyVersion,
      int itemsVersion,
      int itemCount,
      BigDecimal totalPoints,
      Instant serverTime,
      PolicyAvailability availabilityStatus,
      Instant opensAt,
      Instant closesAt,
      List<Blocker> blockers,
      List<PolicyWarning> warnings,
      Summary latestPublication,
      boolean hasUnpublishedChanges) {}
}
