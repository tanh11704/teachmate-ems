package com.ems.teachmate.guardian.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public record CreateSchoolGuardianInvitationCommand(
    TenantContext tenant,
    UUID classroomId,
    UUID enrollmentId,
    String parentEmail,
    String idempotencyKey) {}
