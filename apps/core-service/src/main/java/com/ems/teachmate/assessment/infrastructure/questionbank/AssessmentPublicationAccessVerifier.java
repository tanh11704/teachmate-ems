package com.ems.teachmate.assessment.infrastructure.questionbank;

import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.questionbank.application.command.AssessmentSnapshotPermission;
import com.ems.teachmate.questionbank.application.port.out.AssessmentAccessVerifier;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** The assessmentId argument is an immutable publicationId, not the editable assessment ID. */
@Component
@RequiredArgsConstructor
public class AssessmentPublicationAccessVerifier implements AssessmentAccessVerifier {
  private final AssessmentPublicationStore publications;
  private final WorkspacePermissions permissions;
  private final AttemptOwnership attempts;

  public void verify(
      TenantContext tenant,
      UUID assessmentId,
      UUID attemptId,
      AssessmentSnapshotPermission permission) {
    if (permission == AssessmentSnapshotPermission.CONTENT_FOR_ATTEMPT
        && attemptId != null
        && attempts.ownsSnapshot(tenant.tenantId(), assessmentId, attemptId, tenant.accountId())) {
      return;
    }
    if (attemptId != null) throw new QuestionAccessDeniedException();
    boolean allowed =
        switch (permission) {
          case PUBLISH -> permissions.has(tenant, "ASSESSMENT_MANAGE");
          case SCOPE_READ ->
              permissions.has(tenant, "ASSESSMENT_MANAGE")
                  || permissions.has(tenant, "ASSESSMENT_REVIEW");
          default -> false;
        };
    if (!allowed || publications.find(tenant, assessmentId).isEmpty())
      throw new QuestionAccessDeniedException();
  }
}
