package com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.classroom.domain.model.ClassroomCollaborator;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.ClassroomCollaboratorEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ClassroomCollaboratorMapper {
  ClassroomCollaborator toDomain(ClassroomCollaboratorEntity entity);

  ClassroomCollaboratorEntity toEntity(ClassroomCollaborator invitation);
}
