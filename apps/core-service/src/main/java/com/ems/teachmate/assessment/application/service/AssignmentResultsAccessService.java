package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.AssignmentResultsAccess;
import com.ems.teachmate.assessment.application.port.out.AssessmentAssignmentStore;
import com.ems.teachmate.assessment.application.port.out.AssessmentPublicationStore;
import com.ems.teachmate.assessment.application.port.out.ClassroomRecipients;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.AssessmentAssignment;
import com.ems.teachmate.assessment.domain.model.AssessmentPublication;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
class AssignmentResultsAccessService implements AssignmentResultsAccess {
  private final AssessmentAuthorization authorization;
  private final AssessmentAssignmentStore assignments;
  private final AssessmentPublicationStore publications;
  private final ClassroomRecipients classrooms;

  @Override
  public ResultScope requireRead(TenantContext tenant, UUID assessmentId, UUID assignmentId) {
    authorization.requireAssignmentRead(tenant);
    AssessmentAssignment assignment =
        assignments
            .find(tenant, assignmentId)
            .filter(a -> a.assessmentId().equals(assessmentId))
            .orElseThrow(this::notFound);
    classrooms.requireReadable(tenant, assignment.classroomId());
    AssessmentPublication publication =
        publications
            .find(tenant, assignment.publicationId())
            .filter(p -> p.assessmentId().equals(assessmentId))
            .orElseThrow(this::notFound);
    return new ResultScope(
        assignment.workspaceId(),
        assignment.id(),
        assignment.assessmentId(),
        publication.id(),
        assignment.classroomId(),
        publication.policySnapshot().withWindow(assignment.opensAt(), assignment.closesAt()));
  }

  @Override
  public ResultScope requireRelease(TenantContext tenant, UUID assessmentId, UUID assignmentId) {
    authorization.requireManage(tenant);
    return requireRead(tenant, assessmentId, assignmentId);
  }

  private AssessmentPolicyException notFound() {
    return new AssessmentPolicyException(AssessmentPolicyError.ASSIGNMENT_NOT_FOUND, null);
  }
}
