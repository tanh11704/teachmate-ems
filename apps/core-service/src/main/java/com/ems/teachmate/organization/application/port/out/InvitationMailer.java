package com.ems.teachmate.organization.application.port.out;

import java.time.Instant;

public interface InvitationMailer {
  boolean send(
      String recipient,
      String organizationName,
      String role,
      String acceptUrl,
      String code,
      Instant expiresAt);
}
