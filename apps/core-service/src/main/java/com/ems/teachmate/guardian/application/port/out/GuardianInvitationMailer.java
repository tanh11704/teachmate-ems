package com.ems.teachmate.guardian.application.port.out;

import java.time.Instant;

public interface GuardianInvitationMailer {
  boolean send(String email, String studentName, String acceptUrl, String code, Instant expiresAt);
}
