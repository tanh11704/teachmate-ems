package com.ems.teachmate.organization.application.port.in;

import com.ems.teachmate.organization.application.command.OrganizationProfileCommand;
import com.ems.teachmate.organization.application.query.OrganizationView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface OrganizationUseCase {
  OrganizationView create(UUID accountId, OrganizationProfileCommand command);

  OrganizationView get(TenantContext tenant);

  OrganizationView update(TenantContext tenant, OrganizationProfileCommand command);
}
