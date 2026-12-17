package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility;
import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility.Eligibility;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource;
import com.ems.teachmate.assessment.application.port.out.AssessmentAccommodationStore;
import com.ems.teachmate.assessment.application.port.out.AssessmentAssignmentStore;
import com.ems.teachmate.assessment.application.port.out.AssessmentPublicationStore;
import com.ems.teachmate.assessment.application.port.out.AssessmentReader;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AttemptStartSourceService implements AttemptStartSource {
  private final AssignmentEligibility eligibility;
  private final AssessmentPublicationStore publications;
  private final AssessmentReader assessments;
  private final AssessmentAccommodationStore accommodations;
  private final Clock clock;
  private final AssessmentAssignmentStore assignments;

  @Override
  @Transactional(readOnly = true)
  public Optional<AssignmentEvidenceContext> assignmentEvidenceContext(
      UUID workspaceId, UUID assignmentId) {
    return assignments.evidenceContext(workspaceId, assignmentId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Optional<StartableAssignment> load(UUID studentId, UUID assignmentId) {
    Eligibility eligible = eligibility.check(studentId, assignmentId, clock.instant());
    if (!eligible.eligible()) return Optional.empty();
    return publications
        .find(eligible.workspaceId(), eligible.publicationId())
        .filter(p -> publications.lockAssessmentForStart(p.workspaceId(), p.assessmentId()))
        .map(
            p ->
                new StartableAssignment(
                    p.workspaceId(),
                    assignmentId,
                    p.assessmentId(),
                    p.id(),
                    p.itemsVersion(),
                    p.title(),
                    p.type(),
                    eligible.opensAt(),
                    eligible.closesAt(),
                    p.policySnapshot(),
                    p.items()));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
  public Optional<ExtraTime> latestExtraTime(UUID workspaceId, UUID assignmentId, UUID studentId) {
    return accommodations
        .latest(workspaceId, assignmentId, studentId)
        .map(revision -> new ExtraTime(revision.id(), revision.extraTimeSeconds()));
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<PublicationDetails> publicationDetails(UUID workspaceId, UUID publicationId) {
    return publications
        .find(workspaceId, publicationId)
        .map(p -> new PublicationDetails(p.title(), p.type()));
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<PolicySnapshot> policyVersion(UUID workspaceId, UUID assessmentId, int version) {
    return assessments.snapshot(workspaceId, assessmentId, version);
  }
}
