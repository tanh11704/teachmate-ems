package com.ems.teachmate.tenancy.application;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Checks current ACTIVE membership and effective permissions in the database on every request. JWT
 * membership claims only select the tenant in TenantContextFilter.
 */
@Component("tenantAuthorization")
@RequiredArgsConstructor
public class TenantAuthorization {
  private final RbacStore rbac;

  public boolean hasPermission(
      Authentication authentication, TenantContext tenant, String permission) {
    return isAccount(authentication, tenant)
        && rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission);
  }

  public boolean isAccount(Authentication authentication, TenantContext tenant) {
    return authentication instanceof JwtAuthenticationToken jwt
        && tenant != null
        && tenant.accountId().toString().equals(jwt.getToken().getSubject());
  }
}
