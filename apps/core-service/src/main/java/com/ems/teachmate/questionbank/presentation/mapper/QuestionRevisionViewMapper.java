package com.ems.teachmate.questionbank.presentation.mapper;

import com.ems.teachmate.questionbank.application.query.QuestionRevisionView;
import com.ems.teachmate.questionbank.domain.model.Question;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface QuestionRevisionViewMapper {
  QuestionRevisionView toView(Question question);
}
