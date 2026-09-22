package com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.identity.domain.model.PermissionDefinition;
import com.ems.teachmate.identity.domain.model.RoleDefinition;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.PermissionEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.RoleEntity;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface RbacMapper {
  PermissionDefinition toDomain(PermissionEntity entity);

  RoleDefinition toDomain(RoleEntity entity);

  RoleEntity toEntity(RoleDefinition role);
}
