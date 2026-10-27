package com.ems.teachmate.classroom.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public record UpdateClassroomCommand(
    TenantContext tenant,
    UUID classroomId,
    String name,
    String subject,
    String gradeLevel,
    String academicYear) {}
