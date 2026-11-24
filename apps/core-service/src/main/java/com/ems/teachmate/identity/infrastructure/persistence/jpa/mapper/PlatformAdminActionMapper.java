package com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.identity.domain.model.PlatformAdminAction;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.PlatformAdminActionEntity;
import org.mapstruct.*;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface PlatformAdminActionMapper {
  PlatformAdminActionEntity toEntity(PlatformAdminAction action);

  PlatformAdminAction toDomain(PlatformAdminActionEntity entity);
}
