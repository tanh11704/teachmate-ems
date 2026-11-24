package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.questionbank.domain.model.AnswerItem;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionConceptMapping;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.AnswerItemEmbeddable;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionConceptMappingEmbeddable;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface QuestionMapper {
  Question toDomain(QuestionEntity entity);

  QuestionEntity toEntity(Question question);

  AnswerItem toDomain(AnswerItemEmbeddable entity);

  AnswerItemEmbeddable toEntity(AnswerItem answer);

  QuestionConceptMapping toDomain(QuestionConceptMappingEmbeddable entity);

  QuestionConceptMappingEmbeddable toEntity(QuestionConceptMapping mapping);
}
