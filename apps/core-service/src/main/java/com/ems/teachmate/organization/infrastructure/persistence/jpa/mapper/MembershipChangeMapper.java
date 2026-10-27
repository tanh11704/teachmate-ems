package com.ems.teachmate.organization.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.organization.domain.model.MembershipChange;
import com.ems.teachmate.organization.infrastructure.persistence.jpa.entity.MembershipChangeEntity;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface MembershipChangeMapper {
  MembershipChange toDomain(MembershipChangeEntity entity);

  MembershipChangeEntity toEntity(MembershipChange change);
}
