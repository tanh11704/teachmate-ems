package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.questionbank.application.query.QuestionDeletionRecord;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionDeletionEntity;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface QuestionDeletionMapper {
  QuestionDeletionEntity toEntity(QuestionDeletionRecord record);
}
