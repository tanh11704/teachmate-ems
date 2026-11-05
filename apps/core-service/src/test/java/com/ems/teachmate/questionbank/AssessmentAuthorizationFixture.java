package com.ems.teachmate.questionbank;

import com.ems.teachmate.questionbank.application.command.AssessmentSnapshotPermission;
import com.ems.teachmate.questionbank.application.port.out.AssessmentAccessVerifier;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Test-only stand-in for authoritative assessment membership/attempt records. No production grants.
 */
class AssessmentAuthorizationFixture implements AssessmentAccessVerifier {
  private final Set<Grant> authorized = ConcurrentHashMap.newKeySet();

  record Grant(
      UUID workspaceId,
      UUID principalId,
      UUID assessmentId,
      UUID attemptId,
      AssessmentSnapshotPermission permission) {}

  record Reference(TenantContext tenant, UUID assessmentId, UUID attemptId) {}

  Reference grant(
      UUID workspaceId,
      UUID assessmentId,
      UUID principalId,
      UUID attemptId,
      Set<AssessmentSnapshotPermission> permissions) {
    for (AssessmentSnapshotPermission permission : permissions)
      authorized.add(
          new Grant(
              workspaceId,
              principalId,
              assessmentId,
              boundAttempt(permission, attemptId),
              permission));
    return new Reference(
        new TenantContext(workspaceId, principalId, "test-assessment-verification"),
        assessmentId,
        attemptId);
  }

  private UUID boundAttempt(AssessmentSnapshotPermission permission, UUID attemptId) {
    return permission == AssessmentSnapshotPermission.CONTENT_FOR_ATTEMPT
            || permission == AssessmentSnapshotPermission.RECORD_ATTEMPT
        ? attemptId
        : null;
  }

  @Override
  public void verify(
      TenantContext tenant,
      UUID assessmentId,
      UUID attemptId,
      AssessmentSnapshotPermission permission) {
    if (!authorized.contains(
        new Grant(tenant.tenantId(), tenant.accountId(), assessmentId, attemptId, permission)))
      throw new QuestionAccessDeniedException();
  }
}
