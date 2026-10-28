package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import java.time.Instant;
import java.util.UUID;

public record Assessment(
    UUID id,
    UUID workspaceId,
    String title,
    AssessmentType type,
    AssessmentStatus status,
    UUID ownerId,
    PolicySnapshot policySnapshot) {
  public Assessment {
    title = normalizeTitle(title);
    if (type == null)
      throw new AssessmentPolicyException(AssessmentPolicyError.INVALID_ASSESSMENT_POLICY, "type");
    if (id == null
        || status == null
        || ownerId == null
        || workspaceId == null
        || policySnapshot == null
        || !id.equals(policySnapshot.assessmentId())
        || !workspaceId.equals(policySnapshot.workspaceId()))
      throw new AssessmentPolicyException(AssessmentPolicyError.INVALID_ASSESSMENT_POLICY, null);
  }

  public static Assessment draft(
      UUID id,
      UUID workspaceId,
      String title,
      AssessmentType type,
      AssessmentPolicy policy,
      UUID actor,
      Instant now) {
    return new Assessment(
        id,
        workspaceId,
        title,
        type,
        AssessmentStatus.DRAFT,
        actor,
        new PolicySnapshot(id, workspaceId, 1, policy, actor, now));
  }

  public record Revision(Assessment assessment, boolean changed) {}

  public Revision revise(
      String title,
      AssessmentType type,
      int expectedVersion,
      AssessmentPolicy policy,
      UUID actor,
      Instant now) {
    if (status != AssessmentStatus.DRAFT)
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_NOT_EDITABLE, null);
    if (type == null)
      throw new AssessmentPolicyException(AssessmentPolicyError.INVALID_ASSESSMENT_POLICY, "type");
    String normalizedTitle = normalizeTitle(title);
    // An immediate identical retry retains the existing version and audit metadata.
    if (policySnapshot.version() == (long) expectedVersion + 1
        && this.type == type
        && this.title.equals(normalizedTitle)
        && policySnapshot.policy().equals(policy)) return new Revision(this, false);
    if (policySnapshot.version() != expectedVersion || expectedVersion == Integer.MAX_VALUE)
      throw new AssessmentPolicyException(AssessmentPolicyError.POLICY_VERSION_CONFLICT, null);
    Assessment revised =
        new Assessment(
            id,
            workspaceId,
            normalizedTitle,
            type,
            status,
            ownerId,
            new PolicySnapshot(id, workspaceId, expectedVersion + 1, policy, actor, now));
    return new Revision(revised, true);
  }

  private static String normalizeTitle(String title) {
    if (title == null || title.isBlank() || title.length() > 160)
      throw new AssessmentPolicyException(AssessmentPolicyError.INVALID_ASSESSMENT_POLICY, "title");
    return title.trim();
  }
}
