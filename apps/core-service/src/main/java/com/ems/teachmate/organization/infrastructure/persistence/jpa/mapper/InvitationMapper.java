package com.ems.teachmate.organization.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.organization.domain.model.Invitation;
import com.ems.teachmate.organization.infrastructure.persistence.jpa.entity.InvitationEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface InvitationMapper {
  @Mapping(target = "accept", ignore = true)
  @Mapping(target = "revoke", ignore = true)
  Invitation toDomain(InvitationEntity entity);

  InvitationEntity toEntity(Invitation invitation);
}
