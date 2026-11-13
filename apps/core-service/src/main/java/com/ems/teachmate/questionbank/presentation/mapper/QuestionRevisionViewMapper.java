package com.ems.teachmate.questionbank.presentation.mapper;

import com.ems.teachmate.questionbank.application.query.QuestionRevisionConcept;
import com.ems.teachmate.questionbank.application.query.QuestionRevisionView;
import com.ems.teachmate.questionbank.domain.model.Question;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface QuestionRevisionViewMapper {
  @Mapping(target = "conceptMappings", source = "conceptMappings")
  QuestionRevisionView toView(Question question, List<QuestionRevisionConcept> conceptMappings);
}
