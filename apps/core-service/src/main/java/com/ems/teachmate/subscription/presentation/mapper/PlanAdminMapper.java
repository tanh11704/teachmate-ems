package com.ems.teachmate.subscription.presentation.mapper;

import com.ems.teachmate.subscription.application.command.*;
import com.ems.teachmate.subscription.application.query.PlanSummaryView;
import com.ems.teachmate.subscription.domain.exception.InvalidPlanTermsException;
import com.ems.teachmate.subscription.domain.model.*;
import com.ems.teachmate.subscription.presentation.controller.PlanAdminController.*;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface PlanAdminMapper {
  CreatePlanCommand create(CreateRequest request, UUID actor);

  SchedulePlanVersionCommand schedule(VersionRequest request, String planCode, UUID actor);

  default PlanCode code(String value) {
    return new PlanCode(value);
  }

  @Mapping(target = "isDefaultFor", source = "defaultFor")
  Summary summary(PlanSummaryView view);

  @Mapping(target = "features", source = "enabledFeatures")
  Terms terms(PlanTerms terms);

  @Mapping(
      target = "status",
      expression =
          "java(v.effectiveFrom().isAfter(now) ? \"SCHEDULED\" : Integer.valueOf(v.version()).equals(current) ? \"CURRENT\" : \"SUPERSEDED\")")
  Version version(PlanVersion v, @Context Instant now, @Context Integer current);

  default List<Quota> quotas(Map<QuotaCode, QuotaLimit> quotas) {
    return quotas.entrySet().stream()
        .map(e -> new Quota(e.getKey(), e.getValue().limit(), e.getValue().unlimited()))
        .toList();
  }

  default PlanTerms terms(TermsInput input) {
    try {
      Map<QuotaCode, QuotaLimit> quotas = new EnumMap<>(QuotaCode.class);
      for (QuotaInput quota : input.quotas()) {
        if (quotas.put(
                QuotaCode.valueOf(quota.code()), new QuotaLimit(quota.limit(), quota.unlimited()))
            != null) {
          throw new InvalidPlanTermsException("Mỗi hạn mức chỉ được khai báo một lần.");
        }
      }
      return new PlanTerms(
          input.features().stream().map(FeatureCode::valueOf).collect(Collectors.toSet()), quotas);
    } catch (IllegalArgumentException exception) {
      throw new InvalidPlanTermsException("Mã tính năng hoặc hạn mức không hợp lệ.");
    }
  }

  default Detail detail(Plan plan, Map<SubscriberKind, PlanCode> defaults, Instant now) {
    Integer current = plan.effectiveVersionAt(now).map(PlanVersion::version).orElse(null);
    return new Detail(
        plan.code().value(),
        plan.name(),
        plan.audience(),
        current,
        plan.latestVersion().version(),
        defaults.entrySet().stream()
            .filter(e -> e.getValue().equals(plan.code()))
            .map(Map.Entry::getKey)
            .collect(Collectors.toSet()),
        plan.versions().stream().map(v -> version(v, now, current)).toList());
  }
}
