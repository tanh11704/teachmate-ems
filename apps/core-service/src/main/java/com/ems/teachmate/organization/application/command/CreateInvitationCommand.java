package com.ems.teachmate.organization.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;

public record CreateInvitationCommand(TenantContext tenant, String email, String role) {}
