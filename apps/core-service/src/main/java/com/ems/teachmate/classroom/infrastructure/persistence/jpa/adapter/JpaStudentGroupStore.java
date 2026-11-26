package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.application.port.out.StudentGroupStore;
import com.ems.teachmate.classroom.application.query.*;
import com.ems.teachmate.classroom.domain.exception.*;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.domain.model.StudentGroup;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.*;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.StudentGroupMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaStudentGroupStore implements StudentGroupStore {
  private final JpaStudentGroupRepository groups;
  private final JpaStudentGroupMemberRepository members;
  private final JpaEnrollmentRepository enrollments;
  private final StudentGroupMapper mapper;

  public List<StudentGroupSummaryView> list(UUID workspaceId, UUID classroomId) {
    return groups.summaries(workspaceId, classroomId);
  }

  public Optional<StudentGroup> find(UUID workspaceId, UUID classroomId, UUID groupId) {
    return groups
        .findByWorkspaceIdAndClassroomIdAndId(workspaceId, classroomId, groupId)
        .map(mapper::toDomain);
  }

  public boolean nameTaken(UUID workspaceId, UUID classroomId, String name, UUID exceptGroupId) {
    return groups.nameTaken(workspaceId, classroomId, name, exceptGroupId);
  }

  public StudentGroup create(TenantContext tenant, UUID classroomId, String name, Instant now) {
    StudentGroupEntity entity = new StudentGroupEntity();
    entity.setId(UUID.randomUUID());
    entity.setWorkspaceId(tenant.tenantId());
    entity.setClassroomId(classroomId);
    entity.setCreatedBy(tenant.accountId());
    entity.setCreatedAt(now.truncatedTo(ChronoUnit.MICROS));
    return save(entity, tenant, name, now);
  }

  public StudentGroup rename(
      TenantContext tenant, UUID classroomId, UUID groupId, String name, Instant now) {
    return save(
        groups
            .findByWorkspaceIdAndClassroomIdAndId(tenant.tenantId(), classroomId, groupId)
            .orElseThrow(StudentGroupNotFoundException::new),
        tenant,
        name,
        now);
  }

  private StudentGroup save(
      StudentGroupEntity entity, TenantContext tenant, String name, Instant now) {
    entity.setName(name);
    entity.setUpdatedBy(tenant.accountId());
    entity.setUpdatedAt(now.truncatedTo(ChronoUnit.MICROS));
    try {
      return mapper.toDomain(groups.saveAndFlush(entity));
    } catch (DataIntegrityViolationException exception) {
      if (exception.getMostSpecificCause().getMessage().contains("uq_student_group_name"))
        throw new StudentGroupRejectedException(StudentGroupRejection.NAME_TAKEN);
      throw exception;
    }
  }

  public Map<UUID, UUID> activeEnrollmentStudents(
      UUID workspaceId, UUID classroomId, Collection<UUID> ids) {
    if (ids.isEmpty()) return Map.of();
    return enrollments
        .findByWorkspaceIdAndClassroomIdAndIdInAndStatus(
            workspaceId, classroomId, ids, EnrollmentStatus.ACTIVE)
        .stream()
        .collect(Collectors.toMap(EnrollmentEntity::getId, EnrollmentEntity::getStudentId));
  }

  public Set<UUID> activeMemberEnrollmentIds(UUID workspaceId, UUID groupId) {
    return members.findByWorkspaceIdAndGroupIdAndRemovedAtIsNull(workspaceId, groupId).stream()
        .map(StudentGroupMemberEntity::getEnrollmentId)
        .collect(Collectors.toSet());
  }

  public void addMembers(
      TenantContext tenant, UUID classroomId, UUID groupId, Map<UUID, UUID> students, Instant now) {
    for (Map.Entry<UUID, UUID> entry : students.entrySet()) {
      StudentGroupMemberEntity entity = new StudentGroupMemberEntity();
      entity.setId(UUID.randomUUID());
      entity.setWorkspaceId(tenant.tenantId());
      entity.setClassroomId(classroomId);
      entity.setGroupId(groupId);
      entity.setEnrollmentId(entry.getKey());
      entity.setStudentId(entry.getValue());
      entity.setAddedBy(tenant.accountId());
      entity.setAddedAt(now.truncatedTo(ChronoUnit.MICROS));
      members.save(entity);
    }
    members.flush();
  }

  public boolean removeMember(
      TenantContext tenant, UUID classroomId, UUID groupId, UUID enrollmentId, Instant now) {
    Optional<StudentGroupMemberEntity> found =
        members.findByWorkspaceIdAndClassroomIdAndGroupIdAndEnrollmentIdAndRemovedAtIsNull(
            tenant.tenantId(), classroomId, groupId, enrollmentId);
    if (found.isEmpty()) return false;
    StudentGroupMemberEntity entity = found.get();
    entity.setRemovedAt(now.truncatedTo(ChronoUnit.MICROS));
    entity.setRemovedBy(tenant.accountId());
    members.saveAndFlush(entity);
    return true;
  }

  public List<StudentGroupMemberRow> activeMembers(UUID workspaceId, UUID groupId) {
    return members.activeMembers(workspaceId, groupId);
  }

  public List<UUID> currentRecipients(UUID workspaceId, UUID classroomId, UUID groupId) {
    return members.currentRecipients(workspaceId, classroomId, groupId);
  }

  public List<UUID> membersAt(UUID workspaceId, UUID groupId, Instant at) {
    return members.membersAt(workspaceId, groupId, at);
  }
}
