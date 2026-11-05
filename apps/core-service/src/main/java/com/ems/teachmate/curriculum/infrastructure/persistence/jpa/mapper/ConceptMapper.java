package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.ConceptEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ConceptMapper {
  Concept toDomain(ConceptEntity entity);

  ConceptEntity toEntity(Concept concept);
}
