package com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.classroom.domain.model.Classroom;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.ClassroomEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface ClassroomMapper {
  @Mapping(target = "archive", ignore = true)
  Classroom toDomain(ClassroomEntity entity);

  @Mapping(target = "capacity", ignore = true)
  @Mapping(target = "joinCodeExpiresAt", ignore = true)
  ClassroomEntity toEntity(Classroom classroom);

  @Mapping(target = "capacity", ignore = true)
  @Mapping(target = "joinCodeExpiresAt", ignore = true)
  @Mapping(target = "joinCode", ignore = true)
  void updateMetadata(Classroom source, @MappingTarget ClassroomEntity target);

  JoinTarget toJoinTarget(ClassroomEntity entity);
}
