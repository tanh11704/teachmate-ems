package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.classroom.application.port.in.ClassroomEnrollmentQuery;
import com.ems.teachmate.classroom.application.port.out.ClassroomStore;
import com.ems.teachmate.classroom.application.service.ClassroomAssessmentAccessService;
import com.ems.teachmate.classroom.domain.model.*;
import com.ems.teachmate.identity.application.port.out.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

class ClassroomAssessmentAccessTests {
  final ClassroomStore classrooms = mock(ClassroomStore.class);
  final MembershipStore memberships = mock(MembershipStore.class);
  final RbacStore rbac = mock(RbacStore.class);
  final UUID workspace = UUID.randomUUID(),
      teacher = UUID.randomUUID(),
      classroomId = UUID.randomUUID();
  final TenantContext tenant = new TenantContext(workspace, teacher, "test");
  final ClassroomAssessmentAccessService access =
      new ClassroomAssessmentAccessService(
          classrooms,
          memberships,
          rbac,
          new StaticListableBeanFactory().getBeanProvider(ClassroomEnrollmentQuery.class));

  private Classroom classroom(UUID creator) {
    return new Classroom(
        classroomId,
        workspace,
        creator,
        "Lớp Toán",
        "Toán",
        null,
        "ABCD1234",
        ClassroomStatus.ACTIVE,
        Instant.now(),
        Instant.now());
  }

  @Test
  void classroomCreatorNeedsBothLiveTeacherMembershipAndPermission() {
    when(classrooms.findById(tenant, classroomId)).thenReturn(Optional.of(classroom(teacher)));
    when(memberships.hasActiveRole(teacher, workspace, "TEACHER")).thenReturn(true);
    when(rbac.hasEffectivePermission(teacher, workspace, "CLASSROOM_MANAGE")).thenReturn(true);
    assertThat(access.canManage(tenant, classroomId)).isTrue();
    when(memberships.hasActiveRole(teacher, workspace, "TEACHER")).thenReturn(false);
    assertThat(access.canManage(tenant, classroomId)).isFalse();
    when(memberships.hasActiveRole(teacher, workspace, "TEACHER")).thenReturn(true);
    when(rbac.hasEffectivePermission(teacher, workspace, "CLASSROOM_MANAGE")).thenReturn(false);
    assertThat(access.canManage(tenant, classroomId)).isFalse();
  }

  @Test
  void anotherTeacherWithWorkspaceManagePermissionCannotManageThisClass() {
    when(memberships.hasActiveRole(teacher, workspace, "TEACHER")).thenReturn(true);
    when(rbac.hasEffectivePermission(teacher, workspace, "CLASSROOM_MANAGE")).thenReturn(true);
    Classroom other = classroom(UUID.randomUUID());
    when(classrooms.findById(tenant, classroomId)).thenReturn(Optional.of(other));
    when(classrooms.findAll(tenant)).thenReturn(List.of(other));
    assertThat(access.canManage(tenant, classroomId)).isFalse();
    assertThat(access.managedClassrooms(tenant)).isEmpty();
  }

  @Test
  void organizationAdminPermissionAloneDoesNotMakeUserTheResponsibleTeacher() {
    when(rbac.hasEffectivePermission(teacher, workspace, "CLASSROOM_MANAGE")).thenReturn(true);
    assertThat(access.canManage(tenant, classroomId)).isFalse();
    assertThat(access.managedClassrooms(tenant)).isEmpty();
    verifyNoInteractions(classrooms);
  }

  @Test
  void absentEnrollmentImplementationIsReportedRatherThanFabricated() {
    assertThat(access.enrollmentAvailable()).isFalse();
    assertThat(access.hasActiveEnrollment(tenant, classroomId, UUID.randomUUID())).isFalse();
  }
}
