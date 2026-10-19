package com.ems.teachmate.questionbank.application.command;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Trusted in-process capability issued by the assessment module AFTER checking its aggregate,
 * current membership/enrollment, targets, availability and caller/system permissions. Never
 * deserialize this context from HTTP/event payloads or derive grants from token claims. attemptId
 * is required for RECORD_ATTEMPT and must be authorized for this assessment/workspace.
 */
public record AuthorizedAssessmentContext(
    UUID workspaceId,
    UUID assessmentId,
    UUID principalId,
    UUID attemptId,
    Set<AssessmentSnapshotPermission> permissions) {
  public AuthorizedAssessmentContext {
    Objects.requireNonNull(workspaceId);
    Objects.requireNonNull(assessmentId);
    Objects.requireNonNull(principalId);
    permissions = Set.copyOf(permissions);
  }
}
