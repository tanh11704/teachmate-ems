package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.attempt.domain.model.AttemptReview;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface AttemptReviews {
  AttemptReview setOpen(TenantContext tenant, UUID attemptId, boolean open);

  AttemptReview setFlag(TenantContext tenant, UUID attemptId, UUID questionId, boolean flagged);
}
