package com.ems.teachmate.guardian.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public record RevokeGuardianLinkCommand(TenantContext tenant, UUID linkId, String reason) {}
