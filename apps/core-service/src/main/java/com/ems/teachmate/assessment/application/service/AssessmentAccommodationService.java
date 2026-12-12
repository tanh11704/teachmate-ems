package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.AssessmentAccommodations;
import com.ems.teachmate.assessment.application.port.out.AssessmentAccommodationStore;
import com.ems.teachmate.assessment.application.port.out.AssessmentAssignmentStore;
import com.ems.teachmate.assessment.application.port.out.AssessmentPublicationStore;
import com.ems.teachmate.assessment.application.port.out.ClassroomRecipients;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.AssessmentAccommodationRevision;
import com.ems.teachmate.assessment.domain.model.AssessmentAssignment;
import com.ems.teachmate.assessment.domain.model.AssessmentPublication;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class AssessmentAccommodationService implements AssessmentAccommodations {
  private final AccountLookupUseCase accounts;
  private final AssessmentAssignmentStore assignments;
  private final ClassroomRecipients classrooms;
  private final AssessmentPublicationStore publications;
  private final AssessmentAccommodationStore accommodations;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true)
  public Optional<AssessmentAccommodationRevision> get(
      TenantContext tenant, UUID assessmentId, UUID assignmentId, UUID studentId) {
    requireRecipient(tenant, assessmentId, assignmentId, studentId);
    return accommodations.latest(tenant.tenantId(), assignmentId, studentId);
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public AssessmentAccommodationRevision configure(
      TenantContext tenant,
      UUID assessmentId,
      UUID assignmentId,
      UUID studentId,
      int extraTimeSeconds,
      String reason) {
    AssessmentAssignment assignment =
        requireRecipient(tenant, assessmentId, assignmentId, studentId);
    String normalizedReason = reason == null ? "" : reason.strip();
    if (normalizedReason.isBlank()) throw invalid("reason");
    AssessmentPublication publication =
        publications
            .find(tenant, assignment.publicationId())
            .orElseThrow(
                () ->
                    new AssessmentPolicyException(
                        AssessmentPolicyError.ASSIGNMENT_PUBLICATION_NOT_FOUND, null));
    int limit =
        accommodations.maxExtraTimeSeconds(publication.policySnapshot().policy().durationSeconds());
    if (extraTimeSeconds < 0 || extraTimeSeconds > limit) throw invalid("extraTimeSeconds");

    UUID workspaceId = tenant.tenantId();
    if (!accommodations.lockRecipient(workspaceId, assignmentId, studentId)
        || !classrooms.hasCurrentEnrollment(studentId, workspaceId, assignment.classroomId())) {
      throw notFound();
    }
    AssessmentAccommodationRevision previous =
        accommodations.latest(workspaceId, assignmentId, studentId).orElse(null);
    if (previous != null
        && previous.extraTimeSeconds() == extraTimeSeconds
        && previous.reason().equals(normalizedReason)
        && previous.configuredBy().equals(tenant.accountId())) {
      return previous;
    }

    AssessmentAccommodationRevision revision =
        new AssessmentAccommodationRevision(
            UUID.randomUUID(),
            previous == null ? 0 : previous.extraTimeSeconds(),
            extraTimeSeconds,
            normalizedReason,
            tenant.accountId(),
            clock.instant().truncatedTo(ChronoUnit.MICROS));
    accommodations.append(workspaceId, assignmentId, studentId, revision);
    return revision;
  }

  private AssessmentAssignment requireRecipient(
      TenantContext tenant, UUID assessmentId, UUID assignmentId, UUID studentId) {
    if (!accounts.hasActiveRoleAndPermission(
        tenant.accountId(), tenant.tenantId(), "TEACHER", "ASSESSMENT_MANAGE")) {
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
    }
    AssessmentAssignment assignment =
        assignments
            .find(tenant, assignmentId)
            .filter(candidate -> candidate.assessmentId().equals(assessmentId))
            .orElseThrow(AssessmentAccommodationService::notFound);
    classrooms.requireManageable(tenant, assignment.classroomId());
    if (assignment.recipients().stream()
            .noneMatch(recipient -> recipient.studentId().equals(studentId))
        || !classrooms.hasCurrentEnrollment(
            studentId, tenant.tenantId(), assignment.classroomId())) {
      throw notFound();
    }
    return assignment;
  }

  private static AssessmentPolicyException notFound() {
    return new AssessmentPolicyException(AssessmentPolicyError.ASSIGNMENT_NOT_FOUND, null);
  }

  private static AssessmentPolicyException invalid(String field) {
    return new AssessmentPolicyException(
        AssessmentPolicyError.INVALID_ASSIGNMENT_ACCOMMODATION, field);
  }
}
