package com.ems.teachmate.curriculum.domain.model;

import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record PlatformConceptPrerequisite(
    UUID workspaceId,
    UUID subjectId,
    UUID platformConceptId,
    UUID conceptId,
    UUID createdBy,
    Instant createdAt) {
  public PlatformConceptPrerequisite {
    Objects.requireNonNull(workspaceId);
    Objects.requireNonNull(subjectId);
    Objects.requireNonNull(platformConceptId);
    Objects.requireNonNull(conceptId);
    Objects.requireNonNull(createdBy);
    Objects.requireNonNull(createdAt);
    if (PlatformWorkspace.ID.equals(workspaceId))
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.PREREQUISITE_SOURCE_INVALID, "/source");
  }
}
