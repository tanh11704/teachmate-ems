package com.ems.teachmate.subscription.domain.model;

import com.ems.teachmate.subscription.domain.exception.InvalidPlanTermsException;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public record PlanTerms(Set<FeatureCode> enabledFeatures, Map<QuotaCode, QuotaLimit> quotas) {
  public PlanTerms {
    if (enabledFeatures == null || quotas == null) {
      throw new InvalidPlanTermsException("Danh sách tính năng và hạn mức không được để trống.");
    }
    EnumSet<FeatureCode> featuresCopy = EnumSet.noneOf(FeatureCode.class);
    for (FeatureCode feature : enabledFeatures) {
      if (feature == null) {
        throw new InvalidPlanTermsException("Mã tính năng không được để trống.");
      }
      featuresCopy.add(feature);
    }
    EnumMap<QuotaCode, QuotaLimit> quotasCopy = new EnumMap<>(QuotaCode.class);
    for (Map.Entry<QuotaCode, QuotaLimit> entry : quotas.entrySet()) {
      if (entry.getKey() == null || entry.getValue() == null) {
        throw new InvalidPlanTermsException("Mã và giá trị hạn mức không được để trống.");
      }
      quotasCopy.put(entry.getKey(), entry.getValue());
    }
    EnumSet<QuotaCode> missing = EnumSet.allOf(QuotaCode.class);
    missing.removeAll(quotasCopy.keySet());
    if (!missing.isEmpty()) {
      throw new InvalidPlanTermsException("Thiếu cấu hình hạn mức: " + missing);
    }
    enabledFeatures = Collections.unmodifiableSet(featuresCopy);
    quotas = Collections.unmodifiableMap(quotasCopy);
  }

  public boolean grants(FeatureCode feature) {
    return enabledFeatures.contains(feature);
  }

  public QuotaLimit limitOf(QuotaCode quota) {
    return quotas.get(quota);
  }
}
