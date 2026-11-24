package com.ems.teachmate.featureflag.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.featureflag.application.query.FlagChangeView;
import com.ems.teachmate.featureflag.domain.model.*;
import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.entity.*;
import java.util.*;
import org.mapstruct.*;
import tools.jackson.databind.ObjectMapper;

@Mapper(componentModel = "spring")
public interface FeatureFlagPersistenceMapper {
  @Mapping(target = "key", expression = "java(new FlagKey(entity.getKey()))")
  FeatureFlag toDomain(FeatureFlagEntity entity, List<FlagRule> rules);

  @Mapping(target = "key", expression = "java(flag.key().value())")
  FeatureFlagEntity toEntity(FeatureFlag flag);

  FlagRule toDomain(FlagRuleEntity entity);

  @Mapping(target = "previousValue", expression = "java(snapshot(entity.getPreviousValue(),json))")
  @Mapping(target = "newValue", expression = "java(snapshot(entity.getNewValue(),json))")
  FlagChangeView toView(FlagChangeEntity entity, String flagKey, @Context ObjectMapper json);

  default Map<String, Object> snapshot(String value, @Context ObjectMapper json) {
    return value == null
        ? null
        : json.readValue(
            value, json.getTypeFactory().constructMapType(Map.class, String.class, Object.class));
  }
}
