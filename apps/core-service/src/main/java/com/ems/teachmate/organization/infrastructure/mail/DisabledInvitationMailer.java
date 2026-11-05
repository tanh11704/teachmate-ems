package com.ems.teachmate.organization.infrastructure.mail;

import com.ems.teachmate.organization.application.port.out.InvitationMailer;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    name = "teachmate.invitations.mail.enabled",
    havingValue = "false",
    matchIfMissing = true)
class DisabledInvitationMailer implements InvitationMailer {
  @Override
  public boolean send(
      String recipient,
      String organizationName,
      String role,
      String acceptUrl,
      String code,
      Instant expiresAt) {
    return false;
  }
}
