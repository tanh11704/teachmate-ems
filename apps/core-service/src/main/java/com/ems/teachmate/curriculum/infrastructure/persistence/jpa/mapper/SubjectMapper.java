package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.SubjectEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface SubjectMapper {
  Subject toDomain(SubjectEntity entity);

  SubjectEntity toEntity(Subject subject);
}
