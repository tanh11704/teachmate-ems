package com.ems.teachmate.subscription.presentation.mapper;

import com.ems.teachmate.subscription.domain.model.*;
import com.ems.teachmate.subscription.presentation.controller.EntitlementController.*;
import java.util.Arrays;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface EntitlementMapper {
  @Mapping(target = "planCode", expression = "java(entitlement.planCode().value())")
  @Mapping(target = "features", expression = "java(features(entitlement.terms()))")
  @Mapping(target = "quotas", expression = "java(quotas(entitlement.terms()))")
  View view(Entitlement entitlement);

  default List<Feature> features(PlanTerms terms) {
    return Arrays.stream(FeatureCode.values())
        .map(code -> new Feature(code.name(), code.displayName(), terms.grants(code)))
        .toList();
  }

  default List<Quota> quotas(PlanTerms terms) {
    return Arrays.stream(QuotaCode.values())
        .map(
            code -> {
              QuotaLimit limit = terms.limitOf(code);
              return new Quota(code.name(), code.displayName(), limit.limit(), limit.unlimited());
            })
        .toList();
  }
}
