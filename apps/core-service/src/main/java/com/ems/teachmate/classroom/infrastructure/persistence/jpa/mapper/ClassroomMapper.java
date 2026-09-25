package com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.classroom.domain.model.Classroom;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.ClassroomEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ClassroomMapper {
  @Mapping(target = "archive", ignore = true)
  Classroom toDomain(ClassroomEntity entity);

  ClassroomEntity toEntity(Classroom classroom);
}
