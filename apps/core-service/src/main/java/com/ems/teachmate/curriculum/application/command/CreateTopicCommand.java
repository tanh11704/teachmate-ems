package com.ems.teachmate.curriculum.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

/** A null {@code parentId} creates a chapter; otherwise a lesson under that chapter. */
public record CreateTopicCommand(
    TenantContext tenant, UUID subjectId, UUID parentId, String name) {}
