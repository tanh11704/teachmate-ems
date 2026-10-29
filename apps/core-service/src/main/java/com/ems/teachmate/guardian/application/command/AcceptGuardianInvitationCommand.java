package com.ems.teachmate.guardian.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;

public record AcceptGuardianInvitationCommand(
    TenantContext tenant, String secret, String correlationId, String idempotencyKey) {
  @Override
  public String toString() {
    return "AcceptGuardianInvitationCommand[secret=<redacted>]";
  }
}
