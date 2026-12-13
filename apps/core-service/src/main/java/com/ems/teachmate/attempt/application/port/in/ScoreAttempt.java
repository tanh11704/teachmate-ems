package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptScore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;

/** Called only from the authorized submission transaction. */
public interface ScoreAttempt {
  AttemptScore score(TenantContext tenant, Attempt attempt, Instant submittedAt);
}
