package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import java.time.Instant;
import java.util.UUID;

public record PolicySnapshot(
    UUID assessmentId,
    UUID workspaceId,
    int version,
    AssessmentPolicy policy,
    UUID createdBy,
    Instant createdAt) {
  public PolicySnapshot {
    if (assessmentId == null
        || workspaceId == null
        || version < 1
        || policy == null
        || createdBy == null
        || createdAt == null)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.INVALID_ASSESSMENT_POLICY, null, "Snapshot cấu hình không hợp lệ.");
  }
}
