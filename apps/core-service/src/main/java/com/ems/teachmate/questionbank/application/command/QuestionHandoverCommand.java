package com.ems.teachmate.questionbank.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public record QuestionHandoverCommand(
    TenantContext tenant, UUID questionId, Integer expectedVersion, String reason) {}
