package com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.identity.domain.model.RefreshToken;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.RefreshTokenEntity;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface RefreshTokenMapper {
  RefreshToken toDomain(RefreshTokenEntity entity);

  RefreshTokenEntity toEntity(RefreshToken token);
}
