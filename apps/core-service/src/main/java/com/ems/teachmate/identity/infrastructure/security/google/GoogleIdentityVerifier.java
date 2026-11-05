package com.ems.teachmate.identity.infrastructure.security.google;

import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier;
import com.ems.teachmate.identity.domain.exception.InvalidExternalIdentityException;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

@Component
class GoogleIdentityVerifier implements ExternalIdentityVerifier {
  private static final Set<String> ISSUERS =
      Set.of("accounts.google.com", "https://accounts.google.com");
  private final String clientId;
  private final NimbusJwtDecoder decoder =
      NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build();

  GoogleIdentityVerifier(@Value("${GOOGLE_CLIENT_ID:}") String clientId) {
    this.clientId = clientId;
  }

  @Override
  public VerifiedIdentity verifyGoogle(String credential) {
    if (clientId.isBlank()) throw new InvalidExternalIdentityException();
    try {
      Jwt jwt = decoder.decode(credential);
      String email = jwt.getClaimAsString("email");
      boolean verified = Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"));
      if (jwt.getIssuer() == null
          || !ISSUERS.contains(jwt.getIssuer().toString())
          || !jwt.getAudience().contains(clientId)
          || jwt.getSubject() == null
          || email == null) throw new InvalidExternalIdentityException();
      return new VerifiedIdentity(jwt.getSubject(), email, verified);
    } catch (JwtException | IllegalArgumentException exception) {
      throw new InvalidExternalIdentityException();
    }
  }
}
