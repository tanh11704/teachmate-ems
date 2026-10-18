package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.AssessmentQueries;
import com.ems.teachmate.assessment.application.port.out.AssessmentReader;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.Assessment;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AssessmentQueryService implements AssessmentQueries {
  private final AssessmentReader store;
  private final AssessmentAuthorization authorization;

  public AssessmentQueryService(AssessmentReader store, AssessmentAuthorization authorization) {
    this.store = store;
    this.authorization = authorization;
  }

  @Override
  public List<Assessment> list(TenantContext tenant) {
    authorization.requireConfigurationRead(tenant);
    return store.findAll(tenant);
  }

  @Override
  public Assessment get(TenantContext tenant, UUID id) {
    authorization.requireConfigurationRead(tenant);
    return store.find(tenant, id).orElseThrow(AssessmentQueryService::notFound);
  }

  @Override
  public PolicySnapshot snapshot(TenantContext tenant, UUID id, int version) {
    authorization.requireConfigurationRead(tenant);
    return store.snapshot(tenant, id, version).orElseThrow(AssessmentQueryService::notFound);
  }

  private static AssessmentPolicyException notFound() {
    return new AssessmentPolicyException(
        AssessmentPolicyError.ASSESSMENT_NOT_FOUND,
        null,
        "Không tìm thấy đề hoặc phiên bản cấu hình.");
  }
}
