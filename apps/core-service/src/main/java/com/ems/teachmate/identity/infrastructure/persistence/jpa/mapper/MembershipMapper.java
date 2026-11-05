package com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.MembershipEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface MembershipMapper {
  @Mapping(target = "withRole", ignore = true)
  @Mapping(target = "withStatus", ignore = true)
  Membership toDomain(MembershipEntity entity);

  MembershipEntity toEntity(Membership membership);
}
