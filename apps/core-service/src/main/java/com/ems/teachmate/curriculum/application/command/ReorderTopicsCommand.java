package com.ems.teachmate.curriculum.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

/** Reorders the chapters of a subject (null {@code parentId}) or the lessons of a chapter. */
public record ReorderTopicsCommand(
    TenantContext tenant, UUID subjectId, UUID parentId, List<UUID> topicIds) {}
