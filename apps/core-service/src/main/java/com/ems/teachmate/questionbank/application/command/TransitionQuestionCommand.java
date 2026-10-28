package com.ems.teachmate.questionbank.application.command;

import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public record TransitionQuestionCommand(
    TenantContext tenant,
    UUID questionId,
    QuestionLifecycle targetLifecycle,
    Integer expectedVersion) {}
