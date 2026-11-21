package com.ems.teachmate.subscription.presentation.mapper;

import com.ems.teachmate.subscription.domain.model.Entitlement;
import com.ems.teachmate.subscription.domain.model.FeatureCode;
import com.ems.teachmate.subscription.domain.model.PlanTerms;
import com.ems.teachmate.subscription.domain.model.QuotaCode;
import com.ems.teachmate.subscription.domain.model.QuotaLimit;
import com.ems.teachmate.subscription.presentation.controller.EntitlementController.Feature;
import com.ems.teachmate.subscription.presentation.controller.EntitlementController.Quota;
import com.ems.teachmate.subscription.presentation.controller.EntitlementController.SubscriptionSummary;
import com.ems.teachmate.subscription.presentation.controller.EntitlementController.View;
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

  SubscriptionSummary summary(Entitlement.SubscriptionSummary subscription);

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
