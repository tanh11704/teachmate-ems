package com.ems.teachmate.consent;

import static com.ems.teachmate.consent.domain.model.EligibilityDecision.Reason.*;
import static com.ems.teachmate.consent.domain.model.ProcessingPurpose.*;
import static com.ems.teachmate.support.ConsentTestPolicy.*;
import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.consent.domain.exception.ConsentException;
import com.ems.teachmate.consent.domain.model.*;
import com.ems.teachmate.consent.domain.model.ProcessingPolicy.*;
import com.ems.teachmate.consent.domain.service.EligibilityRules;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EligibilityRulesTests {
  private static final Instant NOW = Instant.parse("2026-12-12T00:00:00Z");
  private final ProcessingPolicy current = policy(1, true, Basis.CONSENT);

  @Test
  void unknownJurisdictionPolicyAndAgeNeverImplyExemption() {
    assertThat(
            EligibilityRules.evaluate(current, "GROUP", null, CORE_ASSESSMENT, List.of(), NOW)
                .reason())
        .isEqualTo(JURISDICTION_UNKNOWN);
    assertThat(
            EligibilityRules.evaluate(null, "GROUP", JURISDICTION, CORE_ASSESSMENT, List.of(), NOW)
                .reason())
        .isEqualTo(POLICY_UNKNOWN);
    assertThat(
            EligibilityRules.evaluate(current, null, JURISDICTION, CORE_ASSESSMENT, List.of(), NOW)
                .reason())
        .isEqualTo(AGE_GROUP_UNKNOWN);
  }

  @Test
  void validityDependsOnFreshStatusEffectiveWindowAndPolicyVersion() {
    GuardianConsent grant = granted(current);
    assertThat(decide(current, CORE_ASSESSMENT, List.of()).reason()).isEqualTo(CONSENT_MISSING);
    EligibilityDecision valid = decide(current, CORE_ASSESSMENT, List.of(grant));
    assertThat(valid.eligible()).isTrue();
    assertThat(valid.policyId()).isEqualTo(current.id());
    assertThat(valid.policyVersion()).isEqualTo(1);
    assertThat(valid.effectiveFrom()).isEqualTo(current.effectiveFrom());
    assertThat(valid.effectiveTo()).isEqualTo(current.effectiveTo());
    assertThat(
            EligibilityRules.evaluate(
                    current,
                    "GROUP",
                    JURISDICTION,
                    CORE_ASSESSMENT,
                    List.of(grant),
                    grant.expiresAt())
                .reason())
        .isEqualTo(CONSENT_EXPIRED);
    assertThat(decide(current, CORE_ASSESSMENT, List.of(grant.withdraw(NOW))).reason())
        .isEqualTo(CONSENT_WITHDRAWN);
    assertThat(decide(current, CORE_ASSESSMENT, List.of(grant.dispute(NOW))).reason())
        .isEqualTo(CONSENT_DISPUTED);
    EligibilityDecision replacement =
        decide(policy(2, true, Basis.CONSENT), CORE_ASSESSMENT, List.of(grant));
    assertThat(replacement.reason()).isEqualTo(CONSENT_MISSING);
    assertThat(replacement.policyVersion()).isEqualTo(2);
    assertThat(
            EligibilityRules.evaluate(
                    current,
                    "GROUP",
                    JURISDICTION,
                    CORE_ASSESSMENT,
                    List.of(grant),
                    current.effectiveTo())
                .reason())
        .isEqualTo(POLICY_UNKNOWN);
  }

  @Test
  void independentBasisAndExemptionArePurposeSpecificAndSecondaryPurposesRequireOptIn() {
    assertThat(
            decide(policy(1, true, Basis.INDEPENDENT_BASIS_APPROVED), CORE_ASSESSMENT, List.of())
                .reason())
        .isEqualTo(INDEPENDENT_BASIS);
    ProcessingPolicy exempt = policy(1, false, Basis.CONSENT);
    assertThat(decide(exempt, CORE_ASSESSMENT, List.of()).reason())
        .isEqualTo(NOT_REQUIRED_BY_POLICY);
    assertThat(decide(exempt, GUARDIAN_DISCLOSURE, List.of()).reason()).isEqualTo(CONSENT_MISSING);
    assertThat(
            decide(
                    policy(1, false, Basis.INDEPENDENT_BASIS_APPROVED),
                    GUARDIAN_DISCLOSURE,
                    List.of())
                .reason())
        .isEqualTo(INDEPENDENT_BASIS);
    for (ProcessingPurpose purpose : List.of(RESEARCH, MODEL_TRAINING, OPTIONAL_TELEMETRY)) {
      assertThat(decide(exempt, purpose, List.of(granted(exempt))).reason())
          .isEqualTo(CONSENT_MISSING);
      assertThatThrownBy(
              () -> new PurposeRule(purpose, Basis.INDEPENDENT_BASIS_APPROVED, null, "Kiểm thử"))
          .isInstanceOf(ConsentException.class);
    }
  }

  private static EligibilityDecision decide(
      ProcessingPolicy policy, ProcessingPurpose purpose, List<GuardianConsent> consents) {
    return EligibilityRules.evaluate(policy, "GROUP", JURISDICTION, purpose, consents, NOW);
  }

  private static ProcessingPolicy policy(int version, boolean needsGuardian, Basis basis) {
    return new ProcessingPolicy(
        UUID.randomUUID(),
        JURISDICTION,
        version,
        Status.PUBLISHED,
        NOW.minusSeconds(60),
        NOW.plusSeconds(120),
        APPROVAL,
        List.of(new AgeGroupRule("GROUP", "Nhóm thử nghiệm", needsGuardian)),
        List.of(
            new PurposeRule(CORE_ASSESSMENT, basis, null, ""),
            new PurposeRule(GUARDIAN_DISCLOSURE, basis, null, ""),
            new PurposeRule(RESEARCH, Basis.CONSENT, null, ""),
            new PurposeRule(MODEL_TRAINING, Basis.CONSENT, null, ""),
            new PurposeRule(OPTIONAL_TELEMETRY, Basis.CONSENT, null, "")),
        UUID.randomUUID(),
        UUID.randomUUID(),
        NOW.minusSeconds(60));
  }

  private static GuardianConsent granted(ProcessingPolicy policy) {
    return new GuardianConsent(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        policy.id(),
        CORE_ASSESSMENT,
        GuardianConsent.Status.ACTIVE,
        NOW.minusSeconds(10),
        NOW.plusSeconds(10),
        null,
        null,
        NOW.minusSeconds(30),
        "Kiểm thử");
  }
}
