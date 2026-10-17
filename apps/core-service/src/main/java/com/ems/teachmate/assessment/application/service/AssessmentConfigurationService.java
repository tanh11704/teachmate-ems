package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.ConfigureAssessmentPolicy;
import com.ems.teachmate.assessment.application.port.out.AssessmentStore;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.Assessment;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AssessmentConfigurationService implements ConfigureAssessmentPolicy {
  private final AssessmentStore store;
  private final AssessmentAuthorization authorization;
  private final Clock clock;

  public AssessmentConfigurationService(
      AssessmentStore store,
      AssessmentAuthorization authorization,
      @Qualifier("assessmentClock") Clock clock) {
    this.store = store;
    this.authorization = authorization;
    this.clock = clock;
  }

  @Override
  @Transactional
  public Assessment configure(
      TenantContext tenant, UUID id, String title, int expectedVersion, AssessmentPolicy policy) {
    authorization.requireManage(tenant);
    if (expectedVersion < 0)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.INVALID_ASSESSMENT_POLICY,
          "expectedVersion",
          "Phiên bản cấu hình không hợp lệ.");
    Optional<Assessment> existing = store.findForUpdate(tenant, id);
    if (existing.isEmpty()) {
      if (expectedVersion != 0)
        throw new AssessmentPolicyException(
            AssessmentPolicyError.ASSESSMENT_NOT_FOUND,
            null,
            "Không tìm thấy đề hoặc phiên bản cấu hình.");
      return store.create(
          tenant,
          Assessment.draft(
              id, tenant.tenantId(), title, policy, tenant.accountId(), clock.instant()));
    }
    Assessment current = existing.get();
    Assessment.Revision revision =
        current.revise(title, expectedVersion, policy, tenant.accountId(), clock.instant());
    return revision.changed() ? store.update(tenant, revision.assessment()) : revision.assessment();
  }
}
