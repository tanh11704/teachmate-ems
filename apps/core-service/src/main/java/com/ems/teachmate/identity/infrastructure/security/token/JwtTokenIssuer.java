package com.ems.teachmate.identity.infrastructure.security.token;

import com.ems.teachmate.identity.application.port.out.TokenIssuer;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.Membership;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
  public IssuedToken issue(
      Account account,
      List<Membership> memberships,
      Map<UUID, Set<String>> permissionsByWorkspace) {
    var now = Clock.systemUTC().instant();
    var expiresAt = now.plus(Duration.ofMinutes(15));
    var scopedPermissions = new LinkedHashMap<String, List<String>>();
    permissionsByWorkspace.entrySet().stream()
        .sorted(Map.Entry.comparingByKey())
        .forEach(
            entry ->
                scopedPermissions.put(
                    entry.getKey().toString(), entry.getValue().stream().sorted().toList()));
    var claims =
        JwtClaimsSet.builder()
            .issuer("teachmate")
            .subject(account.id().toString())
            .issuedAt(now)
            .expiresAt(expiresAt)
            .id(UUID.randomUUID().toString())
            .claim(
                "memberships",
                memberships.stream().map(Membership::workspaceId).map(UUID::toString).toList())
            .claim("roles", memberships.stream().map(Membership::role).distinct().toList())
            .claim(
                "permissions",
                permissionsByWorkspace.values().stream()
                    .flatMap(Set::stream)
                    .distinct()
                    .sorted()
                    .toList())
            .claim("permissionsByWorkspace", scopedPermissions)
            .build();
    var value =
        encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    return new IssuedToken(value, expiresAt);
  }
}
