package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.EnrollmentEntity;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.ClassroomMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.EnrollmentMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaClassroomRepository;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaEnrollmentRepository;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaJoinConsentRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaEnrollmentStore implements EnrollmentStore {
  private final JpaClassroomRepository classrooms;
  private final JpaEnrollmentRepository enrollments;
  private final JpaJoinConsentRepository consents;
  private final ClassroomMapper classroomsMapper;
  private final EnrollmentMapper mapper;

  @Override
  public Optional<JoinTarget> lockByCode(String code) {
    return classrooms.findByJoinCodeForUpdate(code).map(classroomsMapper::toJoinTarget);
  }

  @Override
  public Optional<Enrollment> find(UUID workspaceId, UUID classroomId, UUID studentId) {
    return enrollments
        .findByWorkspaceIdAndClassroomIdAndStudentId(workspaceId, classroomId, studentId)
        .map(mapper::toDomain);
  }

  @Override
  public long count(UUID workspaceId, UUID classroomId) {
    return enrollments.countByWorkspaceIdAndClassroomIdAndStatus(
        workspaceId, classroomId, "ACTIVE");
  }

  @Override
  public boolean hasConsent(UUID workspaceId, UUID studentId) {
    return consents.existsByWorkspaceIdAndStudentIdAndRevokedAtIsNull(workspaceId, studentId);
  }

  @Override
  public Enrollment create(UUID workspaceId, UUID classroomId, UUID studentId) {
    EnrollmentEntity entity = new EnrollmentEntity();
    entity.setId(UUID.randomUUID());
    entity.setWorkspaceId(workspaceId);
    entity.setClassroomId(classroomId);
    entity.setStudentId(studentId);
    entity.setStatus("ACTIVE");
    return mapper.toDomain(enrollments.saveAndFlush(entity));
  }

  @Override
  public List<Enrollment> roster(UUID workspaceId, UUID classroomId) {
    return enrollments
        .findByWorkspaceIdAndClassroomIdOrderByJoinedAtAscIdAsc(workspaceId, classroomId)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }
}
