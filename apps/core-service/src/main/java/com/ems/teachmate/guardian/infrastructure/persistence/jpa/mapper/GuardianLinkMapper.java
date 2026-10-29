package com.ems.teachmate.guardian.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.guardian.domain.model.GuardianLink;
import com.ems.teachmate.guardian.infrastructure.persistence.jpa.entity.GuardianLinkEntity;
import org.mapstruct.*;

@Mapper(componentModel = "spring")
public interface GuardianLinkMapper {

  GuardianLink toDomain(GuardianLinkEntity entity);

  GuardianLinkEntity toEntity(GuardianLink model);
}
