package com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.identity.domain.model.WorkspaceProfile;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.WorkspaceEntity;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface WorkspaceMapper {
  WorkspaceProfile toDomain(WorkspaceEntity entity);

  @org.mapstruct.Mapping(target = "status", ignore = true)
  WorkspaceEntity toEntity(WorkspaceProfile workspace);
}
