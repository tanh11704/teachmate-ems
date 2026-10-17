package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.ClassroomAssessmentAccess;
import com.ems.teachmate.classroom.application.port.in.ClassroomEnrollmentQuery;
import com.ems.teachmate.classroom.application.port.out.ClassroomStore;
import com.ems.teachmate.classroom.application.query.ClassroomView;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClassroomAssessmentAccessService implements ClassroomAssessmentAccess {
  private final ClassroomStore classrooms;
  private final MembershipStore memberships;
  private final RbacStore rbac;
  private final ObjectProvider<ClassroomEnrollmentQuery> enrollments;

  public ClassroomAssessmentAccessService(
      ClassroomStore classrooms,
      MembershipStore memberships,
      RbacStore rbac,
      ObjectProvider<ClassroomEnrollmentQuery> enrollments) {
    this.classrooms = classrooms;
    this.memberships = memberships;
    this.rbac = rbac;
    this.enrollments = enrollments;
  }

  public boolean enrollmentAvailable() {
    return enrollments.getIfAvailable() != null;
  }

  private boolean hasTeacherPermission(TenantContext tenant) {
    return memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "TEACHER")
        && rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CLASSROOM_MANAGE");
  }

  @Transactional(readOnly = true)
  public boolean canManage(TenantContext tenant, UUID classroomId) {
    return classroomId != null
        && hasTeacherPermission(tenant)
        && classrooms
            .findById(tenant, classroomId)
            .filter(c -> c.createdBy().equals(tenant.accountId()))
            .isPresent();
  }

  @Transactional(readOnly = true)
  public List<ClassroomView> managedClassrooms(TenantContext tenant) {
    if (!hasTeacherPermission(tenant)) return List.of();
    return classrooms.findAll(tenant).stream()
        .filter(c -> c.createdBy().equals(tenant.accountId()))
        .map(ClassroomView::from)
        .toList();
  }

  public boolean hasActiveEnrollment(TenantContext tenant, UUID classroomId, UUID studentId) {
    ClassroomEnrollmentQuery query = enrollments.getIfAvailable();
    // Absence means unavailable, never an assumed active enrollment.
    return query != null && query.isActive(tenant, classroomId, studentId);
  }
}
