package com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.identity.domain.model.AuthorizationCode;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AuthorizationCodeEntity;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface AuthorizationCodeMapper {
  AuthorizationCode toDomain(AuthorizationCodeEntity entity);

  AuthorizationCodeEntity toEntity(AuthorizationCode code);
}
