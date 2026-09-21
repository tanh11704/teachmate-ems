package com.ems.teachmate.identity.infrastructure.security.token;

import com.ems.teachmate.identity.application.port.out.TokenIssuer;
import com.ems.teachmate.identity.domain.model.Account;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class JwtTokenIssuer implements TokenIssuer {
  private final JwtEncoder encoder;

  @Override
  public IssuedToken issue(Account account) {
    var now = Clock.systemUTC().instant();
    var expiresAt = now.plus(Duration.ofMinutes(15));
    var claims =
        JwtClaimsSet.builder()
            .issuer("teachmate")
            .subject(account.id().toString())
            .issuedAt(now)
            .expiresAt(expiresAt)
            .id(UUID.randomUUID().toString())
            .claim("workspace", account.workspace().name())
            .build();
    var value =
        encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    return new IssuedToken(value, expiresAt);
  }
}
