package com.ems.teachmate.questionbank.application.query;

import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import java.time.Instant;
import java.util.UUID;

public record QuestionAuditView(
    UUID actorId,
    String action,
    int version,
    QuestionVisibility visibility,
    String source,
    String sourceDocument,
    String sourceVersion,
    String sourceExam,
    String importBatch,
    Integer sourcePage,
    Instant occurredAt,
    QuestionLifecycle lifecycle,
    QuestionLifecycle fromLifecycle,
    QuestionLifecycle toLifecycle,
    UUID previousAuthorId,
    UUID newAuthorId,
    String reason,
    String authorMembershipState) {}
