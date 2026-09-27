package com.ems.teachmate.questionbank.domain.model;

import java.time.Instant;
import java.util.UUID;

public record QuestionStatistics(
    UUID questionId,
    long sampleSize,
    long correctCount,
    double correctRate,
    double difficultyIndex,
    Instant updatedAt) {}
