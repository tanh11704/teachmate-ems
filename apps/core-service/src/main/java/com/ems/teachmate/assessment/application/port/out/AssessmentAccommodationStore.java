package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.domain.model.AssessmentAccommodationRevision;
import java.util.Optional;
import java.util.UUID;

public interface AssessmentAccommodationStore {
  boolean lockRecipient(UUID workspaceId, UUID assignmentId, UUID studentId);

  int maxExtraTimeSeconds(int durationSeconds);

  Optional<AssessmentAccommodationRevision> latest(
      UUID workspaceId, UUID assignmentId, UUID studentId);

  void append(
      UUID workspaceId,
      UUID assignmentId,
      UUID studentId,
      AssessmentAccommodationRevision revision);
}
