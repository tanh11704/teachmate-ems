package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentPage;
import com.ems.teachmate.classroom.domain.model.EnrollmentPeriod;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.EnrollmentEntity;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.EnrollmentMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaEnrollmentPeriodRepository;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaEnrollmentRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
  private final Clock clock;
  private final EnrollmentMapper mapper;
  private final JpaEnrollmentPeriods periods;
  private final JpaEnrollmentPeriodRepository periodRepository;

  @Override
  public Map<UUID, List<EnrollmentPeriod>> periods(UUID workspaceId, List<UUID> enrollmentIds) {
    if (enrollmentIds.isEmpty()) return Map.of();
    Map<UUID, List<EnrollmentPeriod>> result = new HashMap<>();
    periodRepository
        .findByWorkspaceIdAndEnrollmentIdInOrderByStartedAtAscIdAsc(workspaceId, enrollmentIds)
        .forEach(
            period ->
                result
                    .computeIfAbsent(period.getEnrollmentId(), ignored -> new ArrayList<>())
                    .add(mapper.toDomain(period)));
    return result;
  }

  @Override
  public Optional<Enrollment> find(UUID workspaceId, UUID classroomId, UUID studentId) {
    return enrollments
        .findByWorkspaceIdAndClassroomIdAndStudentId(workspaceId, classroomId, studentId)
        .map(mapper::toDomain);
  }

  @Override
  public Map<UUID, Enrollment> findByStudents(
      UUID workspaceId, UUID classroomId, java.util.Collection<UUID> studentIds) {
    if (studentIds.isEmpty()) return Map.of();
    return enrollments
        .findByWorkspaceIdAndClassroomIdAndStudentIdIn(workspaceId, classroomId, studentIds)
        .stream()
        .map(mapper::toDomain)
        .collect(
            java.util.stream.Collectors.toMap(
                Enrollment::studentId, java.util.function.Function.identity()));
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
    // Use the lifecycle clock for both endpoints of a period; database/VM clocks may differ.
    entity.setJoinedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
    EnrollmentEntity saved = enrollments.saveAndFlush(entity);
    periods.open(workspaceId, saved.getId(), saved.getJoinedAt(), studentId);
    return mapper.toDomain(saved);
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
