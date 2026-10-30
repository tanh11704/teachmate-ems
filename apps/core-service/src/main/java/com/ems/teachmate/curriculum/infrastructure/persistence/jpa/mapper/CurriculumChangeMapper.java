package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.CurriculumChangeEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface CurriculumChangeMapper {
  CurriculumChange toDomain(CurriculumChangeEntity entity);

  CurriculumChangeEntity toEntity(CurriculumChange change);
}
