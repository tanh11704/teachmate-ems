package com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.identity.domain.model.AccessControlChange;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AccessControlChangeEntity;
import com.ems.teachmate.identity.infrastructure.persistence.snapshot.AccessControlSnapshotCodec;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(
    componentModel = "spring",
    unmappedTargetPolicy = ReportingPolicy.ERROR,
    uses = AccessControlSnapshotCodec.class)
public interface AccessControlChangeMapper {
  @Mapping(target = "previousValue", qualifiedByName = "decodeSnapshot")
  @Mapping(target = "newValue", qualifiedByName = "decodeSnapshot")
  AccessControlChange toDomain(AccessControlChangeEntity entity);

  @Mapping(target = "previousValue", qualifiedByName = "encodeSnapshot")
  @Mapping(target = "newValue", qualifiedByName = "encodeSnapshot")
  AccessControlChangeEntity toEntity(AccessControlChange change);
}
