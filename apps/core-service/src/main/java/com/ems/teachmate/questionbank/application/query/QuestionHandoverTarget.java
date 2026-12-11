package com.ems.teachmate.questionbank.application.query;

import java.util.UUID;

public record QuestionHandoverTarget(UUID accountId, String displayName, String email) {}
