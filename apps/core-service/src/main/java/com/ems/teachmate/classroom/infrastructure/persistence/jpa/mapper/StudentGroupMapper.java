package com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.classroom.domain.model.StudentGroup;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.StudentGroupEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface StudentGroupMapper {
  StudentGroup toDomain(StudentGroupEntity entity);
}
