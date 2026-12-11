package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.application.port.out.StudentAssignmentCatalog.Bucket;
import com.ems.teachmate.assessment.application.query.StudentAssignmentPage;
import com.ems.teachmate.assessment.application.query.StudentAssignmentView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface StudentAssignments {
  StudentAssignmentPage list(TenantContext tenant, Bucket bucket, int page, int size);

  StudentAssignmentView get(TenantContext tenant, UUID assignmentId);
}
