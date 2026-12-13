package com.ems.teachmate.assessment.application.port.out;

import java.util.UUID;

/**
 * Authorizes the learner-safe projection of the publication bound to an owned attempt, even after
 * expiry. The attempt application checks the owner's current permission and assignment eligibility
 * before requesting content. Ownership alone does not authorize grading or reconnect.
 */
public interface AttemptOwnership {
  boolean ownsSnapshot(UUID workspaceId, UUID publicationId, UUID attemptId, UUID studentId);

  boolean isSubmittedSnapshot(UUID workspaceId, UUID publicationId, UUID attemptId, UUID studentId);
}
