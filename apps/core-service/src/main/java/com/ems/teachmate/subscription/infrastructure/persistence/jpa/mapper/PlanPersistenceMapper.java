package com.ems.teachmate.subscription.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.subscription.application.query.PlanChangeView;
import com.ems.teachmate.subscription.domain.model.*;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.*;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import tools.jackson.databind.ObjectMapper;

@Mapper(
    componentModel = "spring",
    imports = {Collectors.class})
public interface PlanPersistenceMapper {
  @Mapping(target = "previousValue", expression = "java(snapshot(entity.getPreviousValue(), json))")
  @Mapping(target = "newValue", expression = "java(snapshot(entity.getNewValue(), json))")
  PlanChangeView toView(PlanChangeEntity entity, String planCode, @Context ObjectMapper json);

  default Map<String, Object> snapshot(String source, @Context ObjectMapper json) {
    return source == null
        ? null
        : json.readValue(
            source, json.getTypeFactory().constructMapType(Map.class, String.class, Object.class));
  }

  @Mapping(target = "id", expression = "java(plan.id())")
  @Mapping(target = "code", expression = "java(plan.code().value())")
  @Mapping(target = "name", expression = "java(plan.name())")
  @Mapping(target = "audience", expression = "java(plan.audience().name())")
  @Mapping(target = "createdAt", expression = "java(plan.versions().get(0).createdAt())")
  @Mapping(
      target = "versions",
      expression =
          "java(plan.versions().stream().map(v -> toEntity(v, plan.id())).collect(Collectors.toSet()))")
  PlanEntity toEntity(Plan plan);

  @Mapping(target = "terms", expression = "java(terms(entity))")
  PlanVersion toDomain(PlanVersionEntity entity);

  @Mapping(
      target = "enabledFeatures",
      expression =
          "java(version.terms().enabledFeatures().stream().map(Enum::name).collect(Collectors.toSet()))")
  @Mapping(target = "quotas", expression = "java(quotas(version.terms()))")
  PlanVersionEntity toEntity(PlanVersion version, UUID planId);

  default Plan toDomain(PlanEntity entity) {
    return Plan.restore(
        entity.getId(),
        new PlanCode(entity.getCode()),
        entity.getName(),
        PlanAudience.valueOf(entity.getAudience()),
        entity.getVersions().stream().map(this::toDomain).toList());
  }

  default PlanTerms terms(PlanVersionEntity entity) {
    try {
      Set<FeatureCode> features =
          entity.getEnabledFeatures().stream()
              .map(FeatureCode::valueOf)
              .collect(Collectors.toSet());
      Map<QuotaCode, QuotaLimit> quotas = new EnumMap<>(QuotaCode.class);
      for (PlanVersionQuotaEmbeddable quota : entity.getQuotas()) {
        quotas.put(
            QuotaCode.valueOf(quota.getCode()),
            new QuotaLimit(quota.getLimit(), quota.isUnlimited()));
      }
      return new PlanTerms(features, quotas);
    } catch (IllegalArgumentException exception) {
      throw new IllegalStateException("Dữ liệu danh mục gói không hợp lệ.", exception);
    }
  }

  default Set<PlanVersionQuotaEmbeddable> quotas(PlanTerms terms) {
    return terms.quotas().entrySet().stream()
        .map(
            e ->
                new PlanVersionQuotaEmbeddable(
                    e.getKey().name(), e.getValue().limit(), e.getValue().unlimited()))
        .collect(Collectors.toSet());
  }
}
