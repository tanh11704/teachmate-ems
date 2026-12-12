package com.ems.teachmate.consent.application.port.in;

import com.ems.teachmate.consent.domain.model.ProcessingPolicy;
import com.ems.teachmate.consent.domain.model.ProcessingPolicy.AgeGroupRule;
import com.ems.teachmate.consent.domain.model.ProcessingPolicy.PurposeRule;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ProcessingPolicyAdministrationUseCase {
  record Draft(
      String jurisdiction,
      int version,
      Instant effectiveFrom,
      Instant effectiveTo,
      List<AgeGroupRule> ageGroups,
      List<PurposeRule> purposes) {}

  ProcessingPolicy create(TenantContext actor, Draft request);

  ProcessingPolicy update(TenantContext actor, UUID id, Draft request);

  void delete(TenantContext actor, UUID id);

  ProcessingPolicy publish(TenantContext actor, UUID id, String approvalReference);
}
