package com.ems.teachmate.subscription.presentation.mapper;

import com.ems.teachmate.subscription.application.query.EntitlementUsageView;
import com.ems.teachmate.subscription.domain.model.*;
import com.ems.teachmate.subscription.presentation.controller.EntitlementController.*;
import java.util.Arrays;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface EntitlementMapper {
  @Mapping(target = "planCode", expression = "java(view.entitlement().planCode().value())")
  @Mapping(target = "features", expression = "java(features(view.entitlement().terms()))")
  @Mapping(target = "quotas", expression = "java(quotas(view))")
  @Mapping(target = "planName", source = "entitlement.planName")
  @Mapping(target = "version", source = "entitlement.version")
  @Mapping(target = "effectiveFrom", source = "entitlement.effectiveFrom")
  @Mapping(target = "source", source = "entitlement.source")
  @Mapping(target = "subscription", source = "entitlement.subscription")
  View view(EntitlementUsageView view);

  SubscriptionSummary summary(Entitlement.SubscriptionSummary subscription);

  default List<Feature> features(PlanTerms terms) {
    return Arrays.stream(FeatureCode.values())
        .map(code -> new Feature(code.name(), code.displayName(), terms.grants(code)))
        .toList();
  }

  default List<Quota> quotas(EntitlementUsageView view) {
    return Arrays.stream(QuotaCode.values())
        .map(
            code -> {
              QuotaLimit limit = view.entitlement().terms().limitOf(code);
              Long used = view.usage().get(code);
              return new Quota(
                  code.name(),
                  code.displayName(),
                  limit.limit(),
                  limit.unlimited(),
                  used,
                  used == null ? null : view.measuredAt(),
                  QuotaUsageStatus.of(limit, used).name());
            })
        .toList();
  }
}
