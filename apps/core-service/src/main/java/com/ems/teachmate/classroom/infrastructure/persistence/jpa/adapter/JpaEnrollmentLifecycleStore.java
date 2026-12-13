package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.application.port.out.EnrollmentLifecycleStore;
import com.ems.teachmate.classroom.application.query.CurrentEnrollment;
import com.ems.teachmate.classroom.application.query.CurrentStudentClassroom;
import com.ems.teachmate.classroom.application.query.StudentEnrollmentPage;
import com.ems.teachmate.classroom.application.query.StudentEnrollmentView;
import com.ems.teachmate.classroom.domain.exception.ClassroomNotFoundException;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentScope;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.ClassroomEntity;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.EnrollmentEntity;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.ClassroomMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.EnrollmentMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaClassroomRepository;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaEnrollmentRepository;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
class JpaEnrollmentLifecycleStore implements EnrollmentLifecycleStore {
  private final JpaClassroomRepository classrooms;
  private final jakarta.persistence.EntityManager entityManager;
  private final Clock clock;
  private final JpaEnrollmentRepository enrollments;
  private final ClassroomMapper classMapper;
  private final EnrollmentMapper mapper;
  private final JpaEnrollmentPeriods periods;

  @Override
  public Optional<UUID> studentOfEnrollment(
      TenantContext tenant, UUID classroomId, UUID enrollmentId) {
    return enrollments.studentOfEnrollment(tenant.tenantId(), classroomId, enrollmentId);
  }

  @Override
  public Optional<UUID> currentStudentOfEnrollment(
      TenantContext tenant, UUID classroomId, UUID enrollmentId) {
    return enrollments.currentStudentOfEnrollment(tenant.tenantId(), classroomId, enrollmentId);
  }

  @Override
  public boolean hasCurrentEnrollment(UUID studentId, UUID workspaceId, UUID classroomId) {
    return enrollments.hasCurrentEnrollment(studentId, workspaceId, classroomId);
  }

  @Override
  public List<CurrentStudentClassroom> currentClassrooms(UUID studentId) {
    return enrollments.currentClassrooms(studentId);
  }

  @Override
  public String currentCode(TenantContext tenant, UUID classroomId) {
    return entity(tenant, classroomId).getJoinCode();
  }

  @Override
  public JoinTarget findClass(TenantContext tenant, UUID classroomId) {
    return classMapper.toJoinTarget(entity(tenant, classroomId));
  }

  @Override
  public JoinTarget lockClass(TenantContext tenant, UUID classroomId) {
    ClassroomEntity locked =
        classrooms
            .lockByWorkspaceIdAndId(tenant.tenantId(), classroomId)
            .orElseThrow(ClassroomNotFoundException::new);
    // Management authorization may have loaded this entity before waiting on the lock.
    // Refresh while holding it so archive/admission/capacity checks use current state.
    entityManager.refresh(locked);
    return classMapper.toJoinTarget(locked);
  }

  @Override
  public JoinTarget updatePolicy(
      TenantContext tenant, UUID classroomId, Integer capacity, Instant expiry) {
    ClassroomEntity entity = entity(tenant, classroomId);
    entity.setCapacity(capacity);
    entity.setJoinCodeExpiresAt(expiry);
    entity.setUpdatedAt(clock.instant());
    return classMapper.toJoinTarget(classrooms.saveAndFlush(entity));
  }

  @Override
  public JoinTarget rotateCode(TenantContext tenant, UUID classroomId, String code) {
    ClassroomEntity entity = entity(tenant, classroomId);
    entity.setJoinCode(code);
    entity.setUpdatedAt(clock.instant());
    return classMapper.toJoinTarget(classrooms.saveAndFlush(entity));
  }

  @Override
  public Enrollment findEnrollment(TenantContext tenant, UUID classroomId, UUID enrollmentId) {
    return mapper.toDomain(enrollment(tenant, classroomId, enrollmentId));
  }

  @Override
  public Enrollment setStatus(
      TenantContext tenant,
      UUID classroomId,
      UUID enrollmentId,
      EnrollmentStatus status,
      Instant now) {
    EnrollmentEntity entity = enrollment(tenant, classroomId, enrollmentId);
    // All status transitions must use this path under the class lock to preserve history.
    if (entity.getStatus() == status) return mapper.toDomain(entity);
    if (status == EnrollmentStatus.ACTIVE)
      periods.open(tenant.tenantId(), enrollmentId, now, tenant.accountId());
    else periods.close(tenant.tenantId(), enrollmentId, status, now, tenant.accountId());
    entity.setStatus(status);
    // PostgreSQL TIMESTAMPTZ stores microseconds; keep immediate responses equal to reloads.
    entity.setStatusChangedAt(now.truncatedTo(ChronoUnit.MICROS));
    entity.setStatusChangedBy(tenant.accountId());
    return mapper.toDomain(enrollments.saveAndFlush(entity));
  }

  @Override
  public Optional<EnrollmentScope> findForStudent(UUID enrollmentId, UUID studentId) {
    return enrollments
        .findByIdAndStudentId(enrollmentId, studentId)
        .map(e -> new EnrollmentScope(e.getWorkspaceId(), mapper.toDomain(e)));
  }

  @Override
  public StudentEnrollmentPage studentEnrollments(UUID studentId, int page, int size) {
    Page<StudentEnrollmentView> result =
        enrollments.findStudentEnrollments(studentId, PageRequest.of(page, size));
    return new StudentEnrollmentPage(
        result.getContent(),
        page,
        size,
        result.getTotalElements(),
        result.getTotalPages(),
        result.hasNext());
  }

  private ClassroomEntity entity(TenantContext tenant, UUID classroomId) {
    return classrooms
        .findByIdAndWorkspaceId(classroomId, tenant.tenantId())
        .orElseThrow(ClassroomNotFoundException::new);
  }

  private EnrollmentEntity enrollment(TenantContext tenant, UUID classroomId, UUID enrollmentId) {
    return enrollments
        .findByIdAndWorkspaceIdAndClassroomId(enrollmentId, tenant.tenantId(), classroomId)
        .orElseThrow(ClassroomNotFoundException::new);
  }

  @Override
  @Transactional(readOnly = true)
  public List<CurrentEnrollment> currentEnrollments(TenantContext tenant, UUID classroomId) {
    return enrollments.currentEnrollments(tenant.tenantId(), classroomId);
  }

  @Override
  @Transactional(readOnly = true)
  public Map<UUID, UUID> currentStudentsOfEnrollments(
      TenantContext tenant, UUID classroomId, Collection<UUID> ids) {
    return ids.isEmpty()
        ? Map.of()
        : enrollments.currentEnrollmentsByIds(tenant.tenantId(), classroomId, ids).stream()
            .collect(Collectors.toMap(e -> e.enrollmentId(), e -> e.studentId()));
  }
}
