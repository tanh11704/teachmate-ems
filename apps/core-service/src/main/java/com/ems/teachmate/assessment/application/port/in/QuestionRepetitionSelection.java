package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.domain.model.RepetitionSelection;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

/**
 * Internal only. TM-56/TM-61 must verify assignment, enrollment and permissions for the student.
 * Policy version, canonical candidate IDs and history must come from trusted server state, never
 * clients. TM-56 must surface shortfall and ratioAdjusted to the teacher; this port grants no
 * access by itself.
 */
public interface QuestionRepetitionSelection {
  RepetitionDecision select(
      TenantContext tenant,
      UUID assessmentId,
      int policyVersion,
      UUID studentAccountId,
      List<UUID> candidateQuestionIds,
      int requestedCount);

  record RepetitionDecision(UUID decisionId, int policyVersion, RepetitionSelection selection) {}
}
