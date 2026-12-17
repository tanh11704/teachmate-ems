package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.domain.model.AssessmentItem;
import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Internal source for the attempt context. Students are identified by their authenticated account.
 */
public interface AttemptStartSource {
  Optional<StartableAssignment> load(UUID studentId, UUID assignmentId);

  /** Publication metadata for an already authorized owner of an attempt. */
  Optional<PublicationDetails> publicationDetails(UUID workspaceId, UUID publicationId);

  Optional<AssignmentEvidenceContext> assignmentEvidenceContext(
      UUID workspaceId, UUID assignmentId);

  record AssignmentEvidenceContext(UUID classroomId, String kind) {}

  Optional<PolicySnapshot> policyVersion(UUID workspaceId, UUID assessmentId, int version);

  Optional<ExtraTime> latestExtraTime(UUID workspaceId, UUID assignmentId, UUID studentId);

  record ExtraTime(UUID revisionId, int seconds) {}

  record PublicationDetails(String title, AssessmentType type) {}

  record StartableAssignment(
      UUID workspaceId,
      UUID assignmentId,
      UUID assessmentId,
      UUID publicationId,
      int itemsVersion,
      String title,
      AssessmentType type,
      Instant assignmentOpensAt,
      Instant assignmentClosesAt,
      PolicySnapshot policySnapshot,
      List<AssessmentItem> items) {
    public StartableAssignment {
      items = List.copyOf(items);
    }
  }
}
