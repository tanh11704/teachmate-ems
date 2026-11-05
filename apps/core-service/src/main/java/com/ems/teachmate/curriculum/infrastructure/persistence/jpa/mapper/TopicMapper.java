package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.TopicEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TopicMapper {
  Topic toDomain(TopicEntity entity);

  TopicEntity toEntity(Topic topic);
}
