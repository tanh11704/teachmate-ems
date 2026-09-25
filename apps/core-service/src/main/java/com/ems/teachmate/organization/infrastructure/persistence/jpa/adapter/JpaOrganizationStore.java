package com.ems.teachmate.organization.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.organization.application.port.out.OrganizationStore;
import com.ems.teachmate.organization.domain.exception.OrganizationSlugUnavailableException;
import com.ems.teachmate.organization.domain.model.Organization;
import com.ems.teachmate.organization.infrastructure.persistence.jpa.mapper.OrganizationMapper;
import com.ems.teachmate.organization.infrastructure.persistence.jpa.repository.JpaOrganizationRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaOrganizationStore implements OrganizationStore {
  private final JpaOrganizationRepository repository;
  private final OrganizationMapper mapper;

  @Override
  public Organization save(Organization organization) {
    try {
      return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(organization)));
    } catch (DataIntegrityViolationException exception) {
      throw new OrganizationSlugUnavailableException();
    }
  }

  @Override
  public Optional<Organization> findById(UUID id) {
    return repository.findByIdAndType(id, "ORGANIZATION").map(mapper::toDomain);
  }

  @Override
  public boolean slugExists(String slug, UUID excludedId) {
    return repository.existsBySlugAndIdNot(slug, excludedId);
  }
}
