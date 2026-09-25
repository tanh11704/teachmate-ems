package com.ems.teachmate.organization.application.port.out;

import com.ems.teachmate.organization.domain.model.Organization;
import java.util.Optional;
import java.util.UUID;

public interface OrganizationStore {
  Organization save(Organization organization);

  Optional<Organization> findById(UUID id);

  boolean slugExists(String slug, UUID excludedId);
}
