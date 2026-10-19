package com.ems.teachmate.curriculum.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

/**
 * Null fields are left unchanged; a blank description clears it; a new {@code lessonId} moves the
 * concept to that lesson.
 */
public record UpdateConceptCommand(
    TenantContext tenant, UUID conceptId, String name, String description, UUID lessonId) {}
