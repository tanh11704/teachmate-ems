package com.ems.teachmate.consent.application.port.in;

import com.ems.teachmate.consent.domain.model.*;
import com.ems.teachmate.consent.domain.model.ProcessingPolicy.AgeGroupRule;
import com.ems.teachmate.consent.domain.model.ProcessingPolicy.PurposeRule;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface GuardianConsentUseCase {
  String RELATIONSHIP_ASSERTION =
      "Tôi xác nhận mình là người giám hộ của học sinh này và đồng ý với từng mục đích đã chọn.";

  record PolicyView(
      UUID id,
      String jurisdiction,
      int version,
      Instant effectiveFrom,
      Instant effectiveTo,
      List<AgeGroupRule> ageGroups,
      List<PurposeRule> purposes,
      String relationshipAssertion) {}

  record CurrentPolicy(boolean enforcementActive, PolicyView policy) {}

  record StudentView(
      boolean enforcementActive,
      PolicyView policy,
      String ageGroupCode,
      List<EligibilityDecision> decisions,
      List<GrantView> grants) {}

  record ChildView(
      UUID studentId,
      String studentDisplayName,
      boolean enforcementActive,
      PolicyView policy,
      List<GrantView> grants) {}

  record GrantView(
      UUID id,
      UUID studentId,
      UUID guardianId,
      UUID guardianLinkId,
      UUID policyId,
      String jurisdiction,
      int policyVersion,
      ProcessingPurpose purpose,
      GuardianConsent.Status status,
      boolean appliesToCurrentPolicy,
      Instant grantedAt,
      Instant expiresAt,
      Instant withdrawnAt,
      Instant disputedAt,
      Instant guardianEmailVerifiedAt,
      String relationshipAssertion) {}

  CurrentPolicy currentPolicy(TenantContext tenant, UUID linkedStudentId);

  StudentView student(TenantContext tenant);

  StudentView declareAgeGroup(TenantContext tenant, UUID policyId, String ageGroupCode);

  ChildView child(TenantContext tenant, UUID studentId);

  List<GrantView> grant(
      TenantContext tenant,
      UUID studentId,
      UUID policyId,
      List<ProcessingPurpose> purposes,
      boolean relationshipAssertion,
      String key);

  GrantView withdraw(TenantContext tenant, UUID id, String reason);

  GrantView dispute(TenantContext tenant, UUID id, String reason);
}
