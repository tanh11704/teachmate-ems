package com.ems.teachmate.identity.infrastructure.security.token;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class JwtAuthoritiesConverter implements Converter<Jwt, JwtAuthenticationToken> {
  @Override
  public JwtAuthenticationToken convert(Jwt jwt) {
    Collection<GrantedAuthority> authorities = new LinkedHashSet<>();
    List<String> roles = jwt.getClaimAsStringList("roles");
    (roles == null ? List.<String>of() : roles)
        .stream()
            .filter(value -> value.matches("[A-Z][A-Z0-9_]{1,31}"))
            .map(value -> new SimpleGrantedAuthority("ROLE_" + value))
            .forEach(authorities::add);
    List<String> permissions = jwt.getClaimAsStringList("permissions");
    (permissions == null ? List.<String>of() : permissions)
        .stream()
            .filter(value -> value.matches("[A-Z][A-Z0-9_]{1,79}"))
            .map(value -> new SimpleGrantedAuthority("PERMISSION_" + value))
            .forEach(authorities::add);
    return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
  }
}
