package com.ems.teachmate.curriculum.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public record CreateConceptCommand(
    TenantContext tenant, UUID lessonId, String name, String description) {}
