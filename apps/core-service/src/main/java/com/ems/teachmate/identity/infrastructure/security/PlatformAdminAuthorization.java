package com.ems.teachmate.identity.infrastructure.security;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component("platformAdminAuthorization")
@RequiredArgsConstructor
public class PlatformAdminAuthorization {
  private final RbacStore rbac;

  public boolean isPlatformAdmin(Authentication authentication) {
    if (!(authentication instanceof JwtAuthenticationToken jwt)) return false;
    try {
      return rbac.hasPlatformPermission(
          UUID.fromString(jwt.getToken().getSubject()), "SYSTEM_MANAGE");
    } catch (IllegalArgumentException exception) {
      return false;
    }
  }
}
