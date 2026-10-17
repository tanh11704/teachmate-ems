package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.query.JoinPreview;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface EnrollmentUseCase {
  JoinPreview preview(TenantContext tenant, String code);

  Enrollment join(TenantContext tenant, String code, UUID classroomId);
}
