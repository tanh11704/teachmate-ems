package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.attempt.domain.model.GradingKey;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface QuestionCorrections {
  GradingKey correctionCandidate(
      TenantContext tenant, UUID publicationId, UUID questionId, int toVersion);

  void recordCorrection(
      TenantContext tenant, UUID publicationId, UUID questionId, int toVersion, String reason);
}
