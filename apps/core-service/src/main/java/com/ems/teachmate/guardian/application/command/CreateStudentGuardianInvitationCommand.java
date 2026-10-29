package com.ems.teachmate.guardian.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;

public record CreateStudentGuardianInvitationCommand(
    TenantContext tenant, String parentEmail, String idempotencyKey) {}
