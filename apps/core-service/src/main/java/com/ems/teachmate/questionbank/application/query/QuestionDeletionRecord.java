package com.ems.teachmate.questionbank.application.query;

import java.time.Instant;
import java.util.UUID;

public record QuestionDeletionRecord(
    UUID questionId,
    UUID workspaceId,
    UUID actorId,
    Instant deletedAt,
    int lastVersion,
    String correlationId) {}
