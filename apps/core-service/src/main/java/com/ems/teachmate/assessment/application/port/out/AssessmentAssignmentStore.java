package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.application.port.in.AttemptStartSource;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

public interface AssessmentAssignmentStore {
  void lockId(UUID id);

  Optional<AssessmentAssignment> find(TenantContext tenant, UUID id);

  Optional<AttemptStartSource.AssignmentEvidenceContext> evidenceContext(UUID workspaceId, UUID id);

  Optional<AssessmentAssignment> findRecipient(UUID studentId, UUID assignmentId);

  boolean existsElsewhere(UUID id, UUID workspaceId);

  List<AssessmentAssignment> findForAssessment(TenantContext tenant, UUID assessmentId);

  Set<UUID> existingRecipients(
      TenantContext tenant, UUID assessmentId, Collection<UUID> studentIds);

  void save(TenantContext tenant, AssessmentAssignment assignment);
}
