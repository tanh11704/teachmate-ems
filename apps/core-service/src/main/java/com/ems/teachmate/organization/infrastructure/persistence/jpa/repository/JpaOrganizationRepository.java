package com.ems.teachmate.organization.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.organization.infrastructure.persistence.jpa.entity.OrganizationEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaOrganizationRepository extends JpaRepository<OrganizationEntity, UUID> {
  Optional<OrganizationEntity> findByIdAndType(UUID id, String type);

  boolean existsBySlugAndIdNot(String slug, UUID id);
}
