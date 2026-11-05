package com.ems.teachmate.curriculum.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public record ReorderConceptsCommand(TenantContext tenant, UUID lessonId, List<UUID> conceptIds) {}
