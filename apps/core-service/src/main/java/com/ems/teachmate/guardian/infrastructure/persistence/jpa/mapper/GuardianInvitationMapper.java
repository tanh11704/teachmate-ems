package com.ems.teachmate.guardian.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.guardian.domain.model.GuardianInvitation;
import com.ems.teachmate.guardian.infrastructure.persistence.jpa.entity.GuardianInvitationEntity;
import org.mapstruct.*;

@Mapper(componentModel = "spring")
public interface GuardianInvitationMapper {
  @Mapping(target = "revoke", ignore = true)
  GuardianInvitation toDomain(GuardianInvitationEntity entity);

  GuardianInvitationEntity toEntity(GuardianInvitation model);
}
