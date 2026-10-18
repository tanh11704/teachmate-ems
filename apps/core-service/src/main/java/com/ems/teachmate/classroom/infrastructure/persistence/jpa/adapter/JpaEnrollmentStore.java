package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentPage;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.EnrollmentEntity;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.EnrollmentMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaEnrollmentRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaEnrollmentStore implements EnrollmentStore {
  private final JpaEnrollmentRepository enrollments;
  private final EnrollmentMapper mapper;

  @Override
  public Optional<Enrollment> find(UUID workspaceId, UUID classroomId, UUID studentId) {
    return enrollments
        .findByWorkspaceIdAndClassroomIdAndStudentId(workspaceId, classroomId, studentId)
        .map(mapper::toDomain);
  }

  @Override
  public long count(UUID workspaceId, UUID classroomId) {
    return enrollments.countByWorkspaceIdAndClassroomIdAndStatus(
        workspaceId, classroomId, EnrollmentStatus.ACTIVE);
  }

  @Override
  public Enrollment create(UUID workspaceId, UUID classroomId, UUID studentId) {
    EnrollmentEntity entity = new EnrollmentEntity();
    entity.setId(UUID.randomUUID());
    entity.setWorkspaceId(workspaceId);
    entity.setClassroomId(classroomId);
    entity.setStudentId(studentId);
    entity.setStatus(EnrollmentStatus.ACTIVE);
    return mapper.toDomain(enrollments.saveAndFlush(entity));
  }

  @Override
  public EnrollmentPage roster(UUID workspaceId, UUID classroomId, int page, int size) {
    Page<EnrollmentEntity> result =
        enrollments.findByWorkspaceIdAndClassroomIdOrderByJoinedAtAscIdAsc(
            workspaceId, classroomId, PageRequest.of(page, size));
    return new EnrollmentPage(
        result.getContent().stream().map(mapper::toDomain).toList(),
        result.getNumber(),
        result.getSize(),
        result.getTotalElements(),
        result.getTotalPages(),
        result.hasNext());
  }
}
