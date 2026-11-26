package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

public interface StudentGroupUseCase {
  List<StudentGroupSummaryView> list(TenantContext tenant, UUID classroomId);

  StudentGroupView detail(TenantContext tenant, UUID classroomId, UUID groupId);

  StudentGroupView create(TenantContext tenant, UUID classroomId, String name);

  StudentGroupView rename(TenantContext tenant, UUID classroomId, UUID groupId, String name);

  StudentGroupView addMembers(
      TenantContext tenant, UUID classroomId, UUID groupId, List<UUID> enrollmentIds);

  void removeMember(TenantContext tenant, UUID classroomId, UUID groupId, UUID enrollmentId);
}
