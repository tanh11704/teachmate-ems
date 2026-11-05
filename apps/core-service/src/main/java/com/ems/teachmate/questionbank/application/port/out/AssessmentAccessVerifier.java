package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.application.command.AssessmentSnapshotPermission;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

/**
 * Implemented by assessment: independently check current aggregate access, membership/enrollment,
 * attempt ownership, targets/window and teacher/system permissions. Caller supplies identifiers,
 * never grants. Throw QuestionAccessDeniedException on denial. Missing implementation fails closed.
 */
public interface AssessmentAccessVerifier {
  void verify(
      TenantContext tenant,
      UUID assessmentId,
      UUID attemptId,
      AssessmentSnapshotPermission permission);
}
