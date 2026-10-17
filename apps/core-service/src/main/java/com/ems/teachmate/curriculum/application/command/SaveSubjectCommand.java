package com.ems.teachmate.curriculum.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

/** {@code subjectId} is null when creating a subject. */
public record SaveSubjectCommand(
    TenantContext tenant, UUID subjectId, String name, String gradeLevel, String framework) {}
