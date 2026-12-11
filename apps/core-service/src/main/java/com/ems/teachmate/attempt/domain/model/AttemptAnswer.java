package com.ems.teachmate.attempt.domain.model;

import java.time.Instant;
import java.util.UUID;

public record AttemptAnswer(UUID questionId, AnswerValue answer, int version, Instant updatedAt) {}
