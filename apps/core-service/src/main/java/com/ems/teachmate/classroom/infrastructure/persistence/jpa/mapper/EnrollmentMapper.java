package com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.EnrollmentEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface EnrollmentMapper {
  Enrollment toDomain(EnrollmentEntity entity);
}
