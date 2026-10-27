package com.ems.teachmate.organization.application.command;

import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public record ChangeMemberStatusCommand(
    TenantContext tenant, UUID membershipId, MembershipStatus status, String reason) {}
