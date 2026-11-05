package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.domain.model.RepetitionSelection;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.UUID;

public interface SelectionDecisionWriter {
  void append(TenantContext tenant, SelectionDecisionRecord decision);

  record SelectionDecisionRecord(
      UUID id,
      UUID assessmentId,
      int policyVersion,
      UUID studentAccountId,
      RepetitionSelection selection,
      Instant decidedAt) {}
}
