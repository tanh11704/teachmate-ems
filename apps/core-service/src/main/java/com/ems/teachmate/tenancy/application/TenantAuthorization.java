package com.ems.teachmate.tenancy.application;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Collection;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component("tenantAuthorization")
public class TenantAuthorization {
  public boolean hasPermission(
      Authentication authentication, TenantContext tenant, String permission) {
    if (!(authentication instanceof JwtAuthenticationToken jwt) || tenant == null) return false;
    if (!tenant.accountId().toString().equals(jwt.getToken().getSubject())) return false;

    Object rawScopes = jwt.getToken().getClaim("permissionsByWorkspace");
    if (!(rawScopes instanceof Map<?, ?> scopes)) return false;
    Object rawPermissions = scopes.get(tenant.tenantId().toString());
    if (!(rawPermissions instanceof Collection<?> permissions)) return false;
    return permissions.stream().anyMatch(permission::equals);
  }
}
