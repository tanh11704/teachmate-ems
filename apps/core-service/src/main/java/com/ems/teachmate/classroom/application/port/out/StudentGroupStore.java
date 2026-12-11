package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.application.query.*;
import com.ems.teachmate.classroom.domain.model.StudentGroup;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;

public interface StudentGroupStore {
  List<StudentGroupSummaryView> list(UUID workspaceId, UUID classroomId);

  Optional<StudentGroup> find(UUID workspaceId, UUID classroomId, UUID groupId);

  boolean nameTaken(UUID workspaceId, UUID classroomId, String name, UUID exceptGroupId);

  StudentGroup create(TenantContext tenant, UUID classroomId, String name, Instant now);

  StudentGroup rename(
      TenantContext tenant, UUID classroomId, UUID groupId, String name, Instant now);

  Map<UUID, UUID> activeEnrollmentStudents(
      UUID workspaceId, UUID classroomId, Collection<UUID> enrollmentIds);

  Set<UUID> activeMemberEnrollmentIds(UUID workspaceId, UUID groupId);

  void addMembers(
      TenantContext tenant,
      UUID classroomId,
      UUID groupId,
      Map<UUID, UUID> enrollmentStudents,
      Instant now);

  boolean removeMember(
      TenantContext tenant, UUID classroomId, UUID groupId, UUID enrollmentId, Instant now);

  List<StudentGroupMemberRow> activeMembers(UUID workspaceId, UUID groupId);

  List<UUID> currentRecipients(UUID workspaceId, UUID classroomId, UUID groupId);

  List<UUID> membersAt(UUID workspaceId, UUID groupId, Instant at);
}
