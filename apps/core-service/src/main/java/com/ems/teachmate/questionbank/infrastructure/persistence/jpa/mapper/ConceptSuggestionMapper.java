package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.questionbank.domain.model.ConceptSuggestion;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionImportConceptSuggestionEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ConceptSuggestionMapper {
  QuestionImportConceptSuggestionEntity toEntity(ConceptSuggestion suggestion);

  @Mapping(target = "withPrimary", ignore = true)
  ConceptSuggestion toDomain(QuestionImportConceptSuggestionEntity entity);
}
