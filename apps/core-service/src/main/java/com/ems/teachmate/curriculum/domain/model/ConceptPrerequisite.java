package com.ems.teachmate.curriculum.domain.model;

import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ConceptPrerequisite(
    UUID workspaceId,
    UUID subjectId,
    UUID prerequisiteSubjectId,
    UUID prerequisiteId,
    UUID conceptId,
    UUID createdBy,
    Instant createdAt) {
  public ConceptPrerequisite {
    Objects.requireNonNull(workspaceId);
    Objects.requireNonNull(subjectId);
    Objects.requireNonNull(prerequisiteSubjectId);
    Objects.requireNonNull(prerequisiteId);
    Objects.requireNonNull(conceptId);
    Objects.requireNonNull(createdBy);
    Objects.requireNonNull(createdAt);
    if (prerequisiteId.equals(conceptId))
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.PREREQUISITE_SELF, "/prerequisiteId");
  }
}
