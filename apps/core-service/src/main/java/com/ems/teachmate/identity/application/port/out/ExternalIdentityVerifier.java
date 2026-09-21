package com.ems.teachmate.identity.application.port.out;

public interface ExternalIdentityVerifier {
  VerifiedIdentity verifyGoogle(String credential);

  record VerifiedIdentity(String subject, String email, boolean emailVerified) {}
}
