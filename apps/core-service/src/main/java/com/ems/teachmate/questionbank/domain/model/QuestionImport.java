package com.ems.teachmate.questionbank.domain.model;

import java.time.Instant;
import java.util.*;

public record QuestionImport(
    UUID id,
    UUID workspaceId,
    UUID ownerId,
    String fileName,
    String contentType,
    String objectKey,
    UUID requestKey,
    String sourceHash,
    String extractorVersion,
    List<ExtractedQuestion> candidates,
    Instant createdAt,
    ImportStatus status,
    int attempts,
    int manualRetries,
    String checkpoint,
    String errorCode,
    Instant leaseUntil,
    Integer pageCount,
    String subject,
    Instant updatedAt,
    Instant completedAt,
    Instant sourcePurgedAt) {
  public QuestionImport {
    candidates = candidates == null ? List.of() : List.copyOf(candidates);
  }

  public QuestionImport(
      UUID id,
      UUID workspaceId,
      UUID ownerId,
      String fileName,
      String contentType,
      String objectKey,
      UUID requestKey,
      String sourceHash,
      String extractorVersion,
      List<ExtractedQuestion> candidates,
      Instant createdAt,
      ImportStatus status,
      int attempts,
      int manualRetries,
      String checkpoint,
      String errorCode,
      Instant leaseUntil,
      Integer pageCount,
      String subject,
      Instant updatedAt) {
    this(
        id,
        workspaceId,
        ownerId,
        fileName,
        contentType,
        objectKey,
        requestKey,
        sourceHash,
        extractorVersion,
        candidates,
        createdAt,
        status,
        attempts,
        manualRetries,
        checkpoint,
        errorCode,
        leaseUntil,
        pageCount,
        subject,
        updatedAt,
        status == ImportStatus.COMPLETED ? updatedAt : null,
        null);
  }

  public QuestionImport(
      UUID id,
      UUID workspaceId,
      UUID ownerId,
      String name,
      String type,
      String key,
      UUID request,
      String hash,
      String version,
      List<ExtractedQuestion> candidates,
      Instant created) {
    this(
        id,
        workspaceId,
        ownerId,
        name,
        type,
        key,
        request,
        hash,
        version,
        candidates,
        created,
        ImportStatus.REVIEW_REQUIRED,
        0,
        0,
        "{}",
        null,
        null,
        1,
        null,
        created);
  }

  public QuestionImport state(
      ImportStatus status,
      int attempts,
      int retries,
      String error,
      Instant lease,
      List<ExtractedQuestion> candidates,
      Integer pages,
      String subject,
      String checkpoint) {
    Instant now = Instant.now();
    return new QuestionImport(
        id,
        workspaceId,
        ownerId,
        fileName,
        contentType,
        objectKey,
        requestKey,
        sourceHash,
        extractorVersion,
        candidates,
        createdAt,
        status,
        attempts,
        retries,
        checkpoint,
        error,
        lease,
        pages,
        subject,
        now,
        status == ImportStatus.COMPLETED && completedAt == null ? now : completedAt,
        sourcePurgedAt);
  }

  public QuestionImport purged(Instant now) {
    return new QuestionImport(
        id,
        workspaceId,
        ownerId,
        fileName,
        contentType,
        objectKey,
        requestKey,
        sourceHash,
        extractorVersion,
        candidates,
        createdAt,
        status == ImportStatus.REVIEW_REQUIRED ? ImportStatus.EXPIRED : status,
        attempts,
        manualRetries,
        checkpoint,
        errorCode,
        leaseUntil,
        pageCount,
        subject,
        updatedAt,
        completedAt,
        now);
  }

  public QuestionImport candidates(List<ExtractedQuestion> candidates) {
    ImportStatus status =
        candidates.stream().anyMatch(q -> q.status() == CandidateStatus.PENDING)
            ? ImportStatus.REVIEW_REQUIRED
            : ImportStatus.COMPLETED;
    return state(
        status, attempts, manualRetries, null, null, candidates, pageCount, subject, checkpoint);
  }
}
