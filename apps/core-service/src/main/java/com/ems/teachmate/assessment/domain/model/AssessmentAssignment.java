package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.*;
import java.time.Instant;
import java.util.*;

public record AssessmentAssignment(
    UUID id,
    UUID workspaceId,
    UUID assessmentId,
    UUID publicationId,
    UUID classroomId,
    AssignmentKind kind,
    AssignmentTargetType targetType,
    String groupLabel,
    Instant opensAt,
    Instant closesAt,
    List<Recipient> recipients,
    List<UUID> conceptIds,
    UUID conceptsConfirmedBy,
    Instant conceptsConfirmedAt,
    UUID assignedBy,
    Instant assignedAt) {
  public record Recipient(UUID enrollmentId, UUID studentId) {
    public Recipient {
      Objects.requireNonNull(enrollmentId);
      Objects.requireNonNull(studentId);
    }
  }

  public AssessmentAssignment {
    Objects.requireNonNull(id);
    Objects.requireNonNull(workspaceId);
    Objects.requireNonNull(assessmentId);
    Objects.requireNonNull(publicationId);
    Objects.requireNonNull(classroomId);
    Objects.requireNonNull(kind);
    Objects.requireNonNull(targetType);
    Objects.requireNonNull(assignedBy);
    Objects.requireNonNull(assignedAt);
    if (opensAt == null || closesAt == null || !closesAt.isAfter(opensAt))
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSIGNMENT_WINDOW_INVALID, "closesAt");
    recipients = recipients == null ? List.of() : List.copyOf(recipients);
    if (recipients.isEmpty()
        || recipients.stream().map(Recipient::studentId).distinct().count() != recipients.size()
        || recipients.stream().map(Recipient::enrollmentId).distinct().count() != recipients.size())
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSIGNMENT_RECIPIENT_NOT_ELIGIBLE, "enrollmentIds");
    groupLabel = groupLabel == null ? null : groupLabel.trim();
    validateGroupLabel(targetType, groupLabel);
    conceptIds = conceptIds == null ? List.of() : List.copyOf(conceptIds);
    if (kind == AssignmentKind.SUPPLEMENTARY && targetType == AssignmentTargetType.CLASSROOM)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSIGNMENT_TARGET_INVALID, "targetType");
    if (kind == AssignmentKind.SUPPLEMENTARY
        && (conceptIds.isEmpty()
            || conceptIds.size() > 100
            || new HashSet<>(conceptIds).size() != conceptIds.size()
            || conceptsConfirmedBy == null
            || conceptsConfirmedAt == null))
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSIGNMENT_CONCEPTS_REQUIRED, "conceptIds");
    if (kind == AssignmentKind.STANDARD
        && (!conceptIds.isEmpty() || conceptsConfirmedBy != null || conceptsConfirmedAt != null))
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSIGNMENT_CONCEPTS_NOT_ALLOWED, "conceptIds");
  }

  public static void validateGroupLabel(AssignmentTargetType target, String label) {
    String trimmed = label == null ? null : label.trim();
    if (target == AssignmentTargetType.GROUP
        ? trimmed == null || trimmed.isEmpty() || trimmed.length() > 80
        : trimmed != null)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSIGNMENT_GROUP_LABEL_INVALID, "groupLabel");
  }

  public int recipientCount() {
    return recipients.size();
  }

  public boolean matchesRequest(
      UUID assessment,
      UUID publication,
      UUID classroom,
      AssignmentKind requestedKind,
      AssignmentTargetType target,
      String label,
      Instant opens,
      Instant closes,
      List<UUID> enrollments,
      List<UUID> concepts,
      boolean confirmed) {
    return assessmentId.equals(assessment)
        && publicationId.equals(publication)
        && classroomId.equals(classroom)
        && kind == requestedKind
        && targetType == target
        && Objects.equals(groupLabel, label == null ? null : label.trim())
        && opensAt.equals(opens)
        && closesAt.equals(closes)
        && (target == AssignmentTargetType.CLASSROOM
            ? enrollments.isEmpty()
            : recipients.stream().map(Recipient::enrollmentId).toList().equals(enrollments))
        && conceptIds.equals(concepts)
        && (kind == AssignmentKind.SUPPLEMENTARY) == confirmed;
  }
}
