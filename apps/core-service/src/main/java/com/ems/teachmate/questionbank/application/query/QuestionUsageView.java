package com.ems.teachmate.questionbank.application.query;

import java.time.Instant;
import java.util.UUID;

public record QuestionUsageView(
    UUID questionId, int version, UUID assessmentId, UUID attemptId, Instant recordedAt) {}
