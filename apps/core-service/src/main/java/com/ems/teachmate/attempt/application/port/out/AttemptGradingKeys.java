package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.GradingKey;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface AttemptGradingKeys {
  GradingKey forSubmittedAttempt(
      TenantContext tenant, Attempt attempt, UUID questionId, int questionVersion);

  GradingKey forSubmittedAttemptAt(
      TenantContext tenant, Attempt attempt, UUID questionId, int keyVersion);

  GradingKey forReviewer(TenantContext tenant, UUID publicationId, UUID questionId, int keyVersion);

  GradingKey pinnedForReviewer(TenantContext tenant, UUID publicationId, UUID questionId);
}
