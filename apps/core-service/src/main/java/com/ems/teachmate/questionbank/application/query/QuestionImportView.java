package com.ems.teachmate.questionbank.application.query;

import com.ems.teachmate.questionbank.domain.model.*;
import java.time.Instant;
import java.util.*;

public record QuestionImportView(
    UUID id,
    String fileName,
    String extractorVersion,
    List<ExtractedQuestion> candidates,
    Instant createdAt,
    ImportStatus status,
    String errorCode,
    int attempts,
    int manualRetries,
    Integer pageCount,
    boolean pageEstimated,
    String subject,
    Instant updatedAt,
    String checkpoint,
    Instant sourcePurgedAt) {
  public static QuestionImportView from(QuestionImport i) {
    return new QuestionImportView(
        i.id(),
        i.fileName(),
        i.extractorVersion(),
        i.candidates(),
        i.createdAt(),
        i.status(),
        i.errorCode(),
        i.attempts(),
        i.manualRetries(),
        i.pageCount(),
        true,
        i.subject(),
        i.updatedAt(),
        i.checkpoint(),
        i.sourcePurgedAt());
  }
}
