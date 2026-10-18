package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.ConfigureAssessmentPolicy;
import com.ems.teachmate.assessment.application.port.out.AssessmentWriter;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.Assessment;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.assessment.domain.model.PolicyWarning;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AssessmentConfigurationService implements ConfigureAssessmentPolicy {
  private final AssessmentWriter store;
  private final AssessmentAuthorization authorization;
  private final Clock clock;

  public AssessmentConfigurationService(
      AssessmentWriter store,
      AssessmentAuthorization authorization,
      @Qualifier("assessmentClock") Clock clock) {
    this.store = store;
    this.authorization = authorization;
    this.clock = clock;
  }

  @Override
  @Transactional
  public Result configure(
      TenantContext tenant, UUID id, String title, int expectedVersion, AssessmentPolicy policy) {
    authorization.requireManage(tenant);
    if (expectedVersion < 0)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.INVALID_ASSESSMENT_POLICY,
          "expectedVersion",
          "Phiên bản cấu hình không hợp lệ.");
    Instant now = clock.instant();
    Optional<Assessment> existing = store.findForUpdate(tenant, id);
    if (existing.isEmpty()) {
      if (expectedVersion != 0) throw notFound();
      Assessment draft =
          Assessment.draft(id, tenant.tenantId(), title, policy, tenant.accountId(), now);
      if (store.createIfAbsent(tenant, draft)) return result(draft, Outcome.CREATED, now);
      // Another request created this ID first (compare with it) or it belongs to another tenant.
      existing = store.findForUpdate(tenant, id);
      if (existing.isEmpty()) throw notFound();
    }
    Assessment current = existing.get();
    Assessment.Revision revision =
        current.revise(title, expectedVersion, policy, tenant.accountId(), now);
    if (!revision.changed()) return result(current, Outcome.UNCHANGED, now);
    store.update(tenant, current.policySnapshot().version(), revision.assessment());
    return result(revision.assessment(), Outcome.REVISED, now);
  }

  private static Result result(Assessment assessment, Outcome outcome, Instant now) {
    return new Result(
        assessment, outcome, PolicyWarning.evaluate(assessment.policySnapshot().policy(), now));
  }

  private static AssessmentPolicyException notFound() {
    return new AssessmentPolicyException(
        AssessmentPolicyError.ASSESSMENT_NOT_FOUND,
        null,
        "Không tìm thấy đề hoặc phiên bản cấu hình.");
  }
}
