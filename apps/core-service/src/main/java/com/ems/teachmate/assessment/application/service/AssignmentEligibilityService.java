package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility;
import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.domain.model.AssessmentAssignment;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AssignmentEligibilityService implements AssignmentEligibility {
  private final AssessmentAssignmentStore assignments;
  private final ClassroomRecipients classrooms;

  @Transactional(readOnly = true)
  public Eligibility check(UUID student, UUID id, Instant now) {
    AssessmentAssignment a = assignments.findRecipient(student, id).orElse(null);
    if (a == null) return new Eligibility(Reason.NOT_RECIPIENT, null, null, null, null, null);
    if (!classrooms.hasCurrentEnrollment(student, a.workspaceId(), a.classroomId()))
      return new Eligibility(Reason.ENROLLMENT_INACTIVE, null, null, null, null, null);
    return new Eligibility(
        Reason.ELIGIBLE,
        a.workspaceId(),
        a.publicationId(),
        a.opensAt(),
        a.closesAt(),
        now.isBefore(a.opensAt())
            ? Window.UPCOMING
            : !now.isBefore(a.closesAt()) ? Window.CLOSED : Window.OPEN);
  }
}
