package com.ems.teachmate.curriculum.domain.model;

import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record TaxonomyRelease(
    UUID id, int version, String note, UUID publishedBy, Instant publishedAt) {
  public TaxonomyRelease {
    if (version <= 0) throw new IllegalArgumentException("version must be positive");
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(publishedBy, "publishedBy");
    Objects.requireNonNull(publishedAt, "publishedAt");
    note = CurriculumText.required(note, 500, CurriculumErrorCode.TAXONOMY_NOTE_INVALID, "/note");
  }
}
