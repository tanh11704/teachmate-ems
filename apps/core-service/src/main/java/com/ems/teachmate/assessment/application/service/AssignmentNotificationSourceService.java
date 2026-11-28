package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.AssignmentNotificationSource;
import com.ems.teachmate.assessment.application.port.out.AssessmentAssignmentStore;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.AssessmentAssignment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AssignmentNotificationSourceService implements AssignmentNotificationSource {
  private final AssessmentAssignmentStore assignments;
  private final AssessmentAuthorization authorization;

  @Transactional(readOnly = true)
  public Snapshot load(TenantContext producer, UUID assessmentId, UUID assignmentId) {
    authorization.requireAssignmentRead(producer);
    AssessmentAssignment assignment =
        assignments
            .find(producer, assignmentId)
            .filter(
                a ->
                    a.assessmentId().equals(assessmentId)
                        && a.assignedBy().equals(producer.accountId()))
            .orElseThrow(
                () ->
                    new AssessmentPolicyException(
                        AssessmentPolicyError.ASSIGNMENT_NOT_FOUND, null));
    return new Snapshot(
        assignment.id(),
        assignment.assignedAt(),
        assignment.recipients().stream().map(AssessmentAssignment.Recipient::studentId).toList());
  }
}
