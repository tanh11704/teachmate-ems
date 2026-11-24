package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.questionbank.domain.model.QuestionImport;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionImportEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface QuestionImportMapper {
  @Mapping(target = "candidates", ignore = true)
  QuestionImportEntity toEntity(QuestionImport batch);
}
