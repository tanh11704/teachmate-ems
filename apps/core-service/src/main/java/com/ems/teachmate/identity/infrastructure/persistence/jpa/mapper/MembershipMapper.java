package com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.MembershipEntity;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface MembershipMapper {
  Membership toDomain(MembershipEntity entity);

  MembershipEntity toEntity(Membership membership);
}
