package com.ems.teachmate.guardian.infrastructure.mail;

import com.ems.teachmate.guardian.application.port.out.GuardianInvitationMailer;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    name = "teachmate.invitations.mail.enabled",
    havingValue = "false",
    matchIfMissing = true)
class DisabledGuardianInvitationMailer implements GuardianInvitationMailer {
  public boolean send(String email, String name, String url, String code, Instant expiry) {
    return false;
  }
}
