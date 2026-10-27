package com.ems.teachmate.organization.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public record ChangeMemberRoleCommand(
    TenantContext tenant, UUID membershipId, String role, String reason) {}
