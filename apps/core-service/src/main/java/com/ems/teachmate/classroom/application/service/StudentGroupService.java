package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.*;
import com.ems.teachmate.classroom.application.port.out.*;
import com.ems.teachmate.classroom.application.query.*;
import com.ems.teachmate.classroom.domain.exception.*;
import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.domain.model.StudentGroup;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StudentGroupService implements StudentGroupUseCase, StudentGroupRecipientQuery {
  private final ClassroomAccess access;
  private final EnrollmentLifecycleStore lifecycle;
  private final StudentGroupStore groups;
  private final AccountDirectoryUseCase accounts;
  private final Clock clock;

  @Transactional(readOnly = true)
  public List<StudentGroupSummaryView> list(TenantContext tenant, UUID classroomId) {
    access.requireReadable(tenant, classroomId);
    return groups.list(tenant.tenantId(), classroomId);
  }

  @Transactional(readOnly = true)
  public StudentGroupView detail(TenantContext tenant, UUID classroomId, UUID groupId) {
    access.requireReadable(tenant, classroomId);
    return view(tenant, find(tenant, classroomId, groupId));
  }

  @Transactional(timeout = 5)
  public StudentGroupView create(TenantContext tenant, UUID classroomId, String raw) {
    lock(tenant, classroomId);
    String name = StudentGroup.normalizeName(raw);
    unique(tenant, classroomId, name, null);
    return view(tenant, groups.create(tenant, classroomId, name, clock.instant()));
  }

  @Transactional(timeout = 5)
  public StudentGroupView rename(TenantContext tenant, UUID classroomId, UUID groupId, String raw) {
    lock(tenant, classroomId);
    StudentGroup group = find(tenant, classroomId, groupId);
    String name = StudentGroup.normalizeName(raw);
    if (group.name().equals(name)) return view(tenant, group);
    unique(tenant, classroomId, name, groupId);
    return view(tenant, groups.rename(tenant, classroomId, groupId, name, clock.instant()));
  }

  @Transactional(timeout = 5)
  public StudentGroupView addMembers(
      TenantContext tenant, UUID classroomId, UUID groupId, List<UUID> enrollmentIds) {
    lock(tenant, classroomId);
    StudentGroup group = find(tenant, classroomId, groupId);
    Set<UUID> ids = new LinkedHashSet<>(enrollmentIds);
    Map<UUID, UUID> students =
        new LinkedHashMap<>(groups.activeEnrollmentStudents(tenant.tenantId(), classroomId, ids));
    if (!students.keySet().containsAll(ids))
      throw new StudentGroupRejectedException(StudentGroupRejection.MEMBER_NOT_IN_CLASSROOM);
    groups.activeMemberEnrollmentIds(tenant.tenantId(), groupId).forEach(students::remove);
    if (!students.isEmpty())
      groups.addMembers(tenant, classroomId, groupId, students, clock.instant());
    return view(tenant, group);
  }

  @Transactional(timeout = 5)
  public void removeMember(
      TenantContext tenant, UUID classroomId, UUID groupId, UUID enrollmentId) {
    lock(tenant, classroomId);
    find(tenant, classroomId, groupId);
    groups.removeMember(tenant, classroomId, groupId, enrollmentId, clock.instant());
  }

  @Transactional(readOnly = true)
  public List<UUID> currentRecipientStudentIds(
      TenantContext tenant, UUID classroomId, UUID groupId) {
    access.requireReadable(tenant, classroomId);
    find(tenant, classroomId, groupId);
    return groups.currentRecipients(tenant.tenantId(), classroomId, groupId);
  }

  @Transactional(readOnly = true)
  public List<UUID> memberStudentIdsAt(
      TenantContext tenant, UUID classroomId, UUID groupId, Instant at) {
    access.requireReadable(tenant, classroomId);
    find(tenant, classroomId, groupId);
    return groups.membersAt(tenant.tenantId(), groupId, at);
  }

  private void lock(TenantContext tenant, UUID classroomId) {
    access.requireManageable(tenant, classroomId);
    if (lifecycle.lockClass(tenant, classroomId).status() == ClassroomStatus.ARCHIVED)
      throw new ArchivedClassroomModificationException();
  }

  private StudentGroup find(TenantContext tenant, UUID classroomId, UUID groupId) {
    return groups
        .find(tenant.tenantId(), classroomId, groupId)
        .orElseThrow(StudentGroupNotFoundException::new);
  }

  private void unique(TenantContext tenant, UUID classroomId, String name, UUID except) {
    if (groups.nameTaken(tenant.tenantId(), classroomId, name, except))
      throw new StudentGroupRejectedException(StudentGroupRejection.NAME_TAKEN);
  }

  private StudentGroupView view(TenantContext tenant, StudentGroup group) {
    List<StudentGroupMemberRow> rows = groups.activeMembers(tenant.tenantId(), group.id());
    Map<UUID, AccountDirectoryUseCase.StudentIdentity> identities =
        accounts.studentsByIds(
            tenant, rows.stream().map(StudentGroupMemberRow::studentId).distinct().toList());
    List<StudentGroupMemberView> members =
        rows.stream()
            .map(
                row -> {
                  AccountDirectoryUseCase.StudentIdentity identity =
                      identities.getOrDefault(
                          row.studentId(),
                          new AccountDirectoryUseCase.StudentIdentity(null, null, null));
                  return new StudentGroupMemberView(
                      row.enrollmentId(),
                      row.studentId(),
                      identity.displayName(),
                      identity.maskedEmail(),
                      identity.email(),
                      row.enrollmentStatus().name(),
                      row.addedAt());
                })
            .toList();
    return new StudentGroupView(
        group.id(),
        group.classroomId(),
        group.name(),
        rows.stream().filter(row -> row.enrollmentStatus() == EnrollmentStatus.ACTIVE).count(),
        group.createdAt(),
        group.updatedAt(),
        members);
  }
}
