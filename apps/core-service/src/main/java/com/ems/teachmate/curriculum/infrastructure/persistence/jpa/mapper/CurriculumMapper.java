package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.curriculum.domain.model.Curriculum;
import com.ems.teachmate.curriculum.domain.model.CurriculumItem;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.CurriculumEntity;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.CurriculumItemEntity;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.SubjectEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface CurriculumMapper {
  Subject toDomain(SubjectEntity entity);

  SubjectEntity toEntity(Subject subject);

  Curriculum toDomain(CurriculumEntity entity);

  @Mapping(target = "items", ignore = true)
  CurriculumEntity toEntity(Curriculum curriculum);

  CurriculumItem toDomain(CurriculumItemEntity entity);

  CurriculumItemEntity toEntity(CurriculumItem item);
}
