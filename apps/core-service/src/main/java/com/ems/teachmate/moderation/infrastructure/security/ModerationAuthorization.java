package com.ems.teachmate.moderation.infrastructure.security;

import com.ems.teachmate.moderation.application.port.out.PlatformPermissionChecker;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class ModerationAuthorization {
  private final PlatformPermissionChecker permissions;

  public ModerationAuthorization(PlatformPermissionChecker permissions) {
    this.permissions = permissions;
  }

  public boolean isModerator(Authentication authentication) {
    if (!(authentication instanceof JwtAuthenticationToken jwt)) {
      return false;
    }
    return permissions.isModerator(UUID.fromString(jwt.getToken().getSubject()));
  }
}
