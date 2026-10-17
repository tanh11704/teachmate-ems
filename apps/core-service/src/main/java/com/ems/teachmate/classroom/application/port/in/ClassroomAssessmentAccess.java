package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.query.ClassroomView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

/** Live classroom authorization and enrollment boundary for assessment assignment. */
public interface ClassroomAssessmentAccess {
  boolean enrollmentAvailable();

  List<ClassroomView> managedClassrooms(TenantContext tenant);

  boolean canManage(TenantContext tenant, UUID classroomId);

  boolean hasActiveEnrollment(TenantContext tenant, UUID classroomId, UUID studentId);
}
