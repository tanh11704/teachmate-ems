package com.ems.teachmate.classroom.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;

public record CreateClassroomCommand(
    TenantContext tenant, String name, String subject, String gradeLevel, String academicYear) {}
