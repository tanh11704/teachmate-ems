package com.ems.teachmate.consent.application.service;

import com.ems.teachmate.consent.application.port.in.ProcessingEligibilityUseCase;
import com.ems.teachmate.consent.application.port.out.*;
import com.ems.teachmate.consent.domain.model.*;
import com.ems.teachmate.consent.domain.service.EligibilityRules;
import com.ems.teachmate.featureflag.application.port.in.FeatureFlagQueryUseCase;
import com.ems.teachmate.guardian.application.port.in.GuardianAccessUseCase;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class ProcessingEligibilityService implements ProcessingEligibilityUseCase {
  private static final String ENFORCEMENT_FLAG = "GUARDIAN_CONSENT_ENFORCEMENT";
  private final PolicyStore policies;
  private final JurisdictionStore jurisdictions;
  private final AgeDeclarationStore ages;
  private final ConsentStore consents;
  private final GuardianAccessUseCase links;
  private final AccountLookupUseCase accounts;
  private final FeatureFlagQueryUseCase flags;
  private final Clock clock;

  record StudentPolicy(String jurisdiction, ProcessingPolicy policy, String ageGroupCode) {}

  public boolean isEnforcementActive() {
    return flags.isEnabledWithoutFallback(ENFORCEMENT_FLAG, null) && policies.hasPublished();
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public boolean eligibleForProcessing(UUID studentId, ProcessingPurpose purpose) {
    consents.lockStudent(studentId);
    return evaluate(studentId, purpose, clock.instant()).eligible();
  }

  public EligibilityDecision evaluate(UUID studentId, ProcessingPurpose purpose, Instant now) {
    StudentPolicy facts = studentPolicy(studentId, now);
    return decisions(studentId, facts, null, List.of(purpose), now).getFirst();
  }

  EligibilityDecision evaluateDisclosure(UUID studentId, UUID guardianId, Instant now) {
    StudentPolicy facts = studentPolicy(studentId, now);
    return decisions(
            studentId, facts, guardianId, List.of(ProcessingPurpose.GUARDIAN_DISCLOSURE), now)
        .getFirst();
  }

  StudentPolicy studentPolicy(UUID studentId, Instant now) {
    String jurisdiction = jurisdictions.verifiedJurisdiction(studentId, now).orElse(null);
    ProcessingPolicy policy =
        jurisdiction == null
            ? null
            : policies
                .published(jurisdiction)
                .filter(candidate -> candidate.effectiveAt(now))
                .orElse(null);
    return new StudentPolicy(
        jurisdiction,
        policy,
        policy == null ? null : ages.latest(studentId, policy.id(), now).orElse(null));
  }

  List<EligibilityDecision> decisions(
      UUID studentId,
      StudentPolicy facts,
      UUID disclosureGuardian,
      List<ProcessingPurpose> purposes,
      Instant now) {
    ProcessingPolicy policy = facts.policy();
    List<GuardianConsent> evidence =
        policy == null || facts.ageGroupCode() == null
            ? List.of()
            : consents.forPolicy(studentId, policy.id()).stream()
                .filter(
                    grant ->
                        disclosureGuardian == null || disclosureGuardian.equals(grant.guardianId()))
                .filter(
                    grant ->
                        grant.statusAt(now) != GuardianConsent.Status.ACTIVE
                            || (links
                                    .activeLinkId(grant.guardianId(), studentId)
                                    .filter(grant.guardianLinkId()::equals)
                                    .isPresent()
                                && accounts.emailVerifiedAt(grant.guardianId()).isPresent()))
                .toList();
    return purposes.stream()
        .map(
            purpose ->
                EligibilityRules.evaluate(
                    policy, facts.ageGroupCode(), facts.jurisdiction(), purpose, evidence, now))
        .toList();
  }
}
