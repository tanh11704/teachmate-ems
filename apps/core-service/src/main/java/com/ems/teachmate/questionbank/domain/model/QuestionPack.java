package com.ems.teachmate.questionbank.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record QuestionPack(
    UUID id,
    String title,
    String subject,
    String coverage,
    UUID coverMediaId,
    String terms,
    Status status,
    int draftRevision,
    UUID createdBy,
    UUID updatedBy,
    Instant createdAt,
    Instant updatedAt,
    List<Item> items) {

  public QuestionPack {
    items = List.copyOf(items);
  }

  public enum RightsBasis {
    PLATFORM_AUTHORED,
    LICENSED_FROM_THIRD_PARTY,
    PUBLIC_DOMAIN,
    CONTRIBUTOR_AGREEMENT
  }

  public enum DeclarationStatus {
    DECLARED
  }

  public enum Status {
    DRAFT
  }

  public record Declaration(
      RightsBasis rightsBasis,
      String evidenceReference,
      UUID declaredBy,
      Instant declaredAt,
      DeclarationStatus status) {}

  public record Provenance(
      String source,
      String sourceDocument,
      String sourceVersion,
      String sourceExam,
      String importBatch,
      Integer sourcePage) {

    public static Provenance from(Question question) {
      return new Provenance(
          question.source(),
          question.sourceDocument(),
          question.sourceVersion(),
          question.sourceExam(),
          question.importBatch(),
          question.sourcePage());
    }

    public boolean declared() {
      return (source != null && !source.isBlank())
          || (sourceDocument != null && !sourceDocument.isBlank());
    }
  }

  public record Item(
      UUID questionId,
      int version,
      String excerpt,
      Provenance provenance,
      Declaration declaration) {}

  public record Publication(int packVersion, Instant publishedAt, QuestionPack snapshot) {}
}
