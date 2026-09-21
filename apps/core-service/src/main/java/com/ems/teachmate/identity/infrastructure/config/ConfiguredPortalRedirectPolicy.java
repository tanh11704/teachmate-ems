package com.ems.teachmate.identity.infrastructure.config;

import com.ems.teachmate.identity.application.port.out.PortalRedirectPolicy;
import com.ems.teachmate.identity.domain.model.Portal;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class ConfiguredPortalRedirectPolicy implements PortalRedirectPolicy {
  private final Map<Portal, String> redirects;

  ConfiguredPortalRedirectPolicy(
      @Value("${AUTH_EDUCATOR_CALLBACK:http://localhost:5173/auth/callback}") String educator,
      @Value("${AUTH_STUDENT_CALLBACK:http://localhost:5174/auth/callback}") String student,
      @Value("${AUTH_PARENT_CALLBACK:http://localhost:5175/auth/callback}") String parent,
      @Value("${AUTH_ADMIN_CALLBACK:http://localhost:5177/auth/callback}") String admin) {
    redirects =
        Map.of(
            Portal.EDUCATOR, educator,
            Portal.STUDENT, student,
            Portal.PARENT, parent,
            Portal.ADMIN, admin);
  }

  @Override
  public boolean allows(Portal portal, String redirectUri) {
    return redirects.get(portal).equals(redirectUri);
  }
}
