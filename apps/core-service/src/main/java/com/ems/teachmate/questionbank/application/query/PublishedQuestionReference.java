package com.ems.teachmate.questionbank.application.query;

import java.util.UUID;

public record PublishedQuestionReference(
    UUID workspaceId, UUID assessmentId, UUID questionId, int version) {}
