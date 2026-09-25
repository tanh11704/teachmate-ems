package com.ems.teachmate.organization.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.organization.domain.model.Organization;
import com.ems.teachmate.organization.infrastructure.persistence.jpa.entity.OrganizationEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface OrganizationMapper {
  Organization toDomain(OrganizationEntity entity);

  @Mapping(target = "type", ignore = true)
  OrganizationEntity toEntity(Organization organization);
}
