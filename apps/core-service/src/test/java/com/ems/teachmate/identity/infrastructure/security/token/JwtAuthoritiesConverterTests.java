package com.ems.teachmate.identity.infrastructure.security.token;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class JwtAuthoritiesConverterTests {
  private final JwtAuthoritiesConverter converter = new JwtAuthoritiesConverter();

  @Test
  void convertsRolesAndDatabaseResolvedPermissionsFromSignedToken() {
    JwtAuthenticationToken authentication = converter.convert(jwt(List.of("TEACHER")));

    assertThat(authentication.getAuthorities())
        .extracting("authority")
        .contains("ROLE_TEACHER", "PERMISSION_SYSTEM_MANAGE")
        .doesNotContain("PERMISSION_CLASSROOM_MANAGE");
  }

  @Test
  void acceptsDatabaseBackedRoleCodesFromSignedToken() {
    JwtAuthenticationToken authentication = converter.convert(jwt(List.of("FUTURE_ROLE")));

    assertThat(authentication.getAuthorities())
        .extracting("authority")
        .containsExactly("ROLE_FUTURE_ROLE", "PERMISSION_SYSTEM_MANAGE");
  }

  private Jwt jwt(List<String> roles) {
    Instant now = Instant.now();
    return Jwt.withTokenValue("test")
        .header("alg", "HS256")
        .subject("account-id")
        .issuedAt(now)
        .expiresAt(now.plusSeconds(60))
        .claim("roles", roles)
        .claim("permissions", List.of("SYSTEM_MANAGE"))
        .build();
  }
}
