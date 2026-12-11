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
    UUID submittedBy,
    Instant submittedAt,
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
    DECLARED,
    VERIFIED
  }

  public enum Status {
    DRAFT,
    REVIEW
  }

  public record Declaration(
      RightsBasis rightsBasis,
      String evidenceReference,
      UUID declaredBy,
      Instant declaredAt,
      DeclarationStatus status,
      UUID verifiedBy,
      Instant verifiedAt) {
    public Declaration verify(UUID reviewer, Instant at) {
      return new Declaration(
          rightsBasis,
          evidenceReference,
          declaredBy,
          declaredAt,
          DeclarationStatus.VERIFIED,
          reviewer,
          at);
    }
  }

  public QuestionPack submit(UUID actor, Instant at) {
    return new QuestionPack(
        id,
        title,
        subject,
        coverage,
        coverMediaId,
        terms,
        Status.REVIEW,
        draftRevision,
        createdBy,
        updatedBy,
        createdAt,
        at,
        actor,
        at,
        items);
  }

  public QuestionPack returnToDraft(Instant at) {
    return new QuestionPack(
        id,
        title,
        subject,
        coverage,
        coverMediaId,
        terms,
        Status.DRAFT,
        draftRevision,
        createdBy,
        updatedBy,
        createdAt,
        at,
        null,
        null,
        items);
  }

  public QuestionPack verifiedSnapshot(UUID reviewer, Instant at) {
    List<Item> verified =
        items.stream()
            .map(
                item ->
                    new Item(
                        item.questionId(),
                        item.version(),
                        item.excerpt(),
                        item.provenance(),
                        item.declaration().verify(reviewer, at)))
            .toList();
    return new QuestionPack(
        id,
        title,
        subject,
        coverage,
        coverMediaId,
        terms,
        status,
        draftRevision,
        createdBy,
        updatedBy,
        createdAt,
        updatedAt,
        submittedBy,
        submittedAt,
        verified);
  }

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
