package com.ems.teachmate.questionbank.application.query;

import java.util.UUID;

public record QuestionVersionRef(UUID questionId, int version) {}
