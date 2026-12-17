package com.ems.teachmate.consent.domain.service;

import static com.ems.teachmate.consent.domain.model.EligibilityDecision.Reason.*;

import com.ems.teachmate.consent.domain.model.*;
import com.ems.teachmate.consent.domain.model.EligibilityDecision.Reason;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public final class EligibilityRules {
  private EligibilityRules() {}

  public static EligibilityDecision evaluate(
      ProcessingPolicy policy,
      String ageGroupCode,
      String jurisdiction,
      ProcessingPurpose purpose,
      List<GuardianConsent> consents,
      Instant now) {
    Reason reason = reason(policy, ageGroupCode, jurisdiction, purpose, consents, now);
    boolean eligible =
        reason == CONSENT_VALID || reason == INDEPENDENT_BASIS || reason == NOT_REQUIRED_BY_POLICY;
    return new EligibilityDecision(
        eligible,
        reason,
        jurisdiction,
        policy == null ? null : policy.id(),
        policy == null ? null : policy.version(),
        purpose,
        policy == null ? null : policy.effectiveFrom(),
        policy == null ? null : policy.effectiveTo(),
        now);
  }

  private static Reason reason(
      ProcessingPolicy policy,
      String ageGroupCode,
      String jurisdiction,
      ProcessingPurpose purpose,
      List<GuardianConsent> consents,
      Instant now) {
    if (jurisdiction == null) return JURISDICTION_UNKNOWN;
    if (policy == null || !policy.jurisdiction().equals(jurisdiction) || !policy.effectiveAt(now))
      return POLICY_UNKNOWN;
    ProcessingPolicy.AgeGroupRule age =
        policy.ageGroups().stream()
            .filter(group -> group.code().equals(ageGroupCode))
            .findFirst()
            .orElse(null);
    if (age == null) return AGE_GROUP_UNKNOWN;
    ProcessingPolicy.PurposeRule rule = policy.rule(purpose).orElse(null);
    if (rule == null) return CONSENT_MISSING;
    if (rule.basis() == ProcessingPolicy.Basis.INDEPENDENT_BASIS_APPROVED) return INDEPENDENT_BASIS;
    if (!age.requiresGuardianConsent()
        && !purpose.requiresExplicitOptIn()
        && purpose != ProcessingPurpose.GUARDIAN_DISCLOSURE) return NOT_REQUIRED_BY_POLICY;

    Set<GuardianConsent.Status> statuses =
        consents.stream()
            .filter(
                consent -> consent.policyId().equals(policy.id()) && consent.purpose() == purpose)
            .filter(consent -> !consent.grantedAt().isAfter(now))
            .map(consent -> consent.statusAt(now))
            .collect(Collectors.toSet());
    if (statuses.contains(GuardianConsent.Status.ACTIVE)) return CONSENT_VALID;
    if (statuses.contains(GuardianConsent.Status.DISPUTED)) return CONSENT_DISPUTED;
    if (statuses.contains(GuardianConsent.Status.WITHDRAWN)) return CONSENT_WITHDRAWN;
    if (statuses.contains(GuardianConsent.Status.EXPIRED)) return CONSENT_EXPIRED;
    return CONSENT_MISSING;
  }
}
