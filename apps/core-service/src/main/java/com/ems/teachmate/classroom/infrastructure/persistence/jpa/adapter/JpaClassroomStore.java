package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.application.port.out.ClassroomStore;
import com.ems.teachmate.classroom.application.query.ClassroomJoinSummary;
import com.ems.teachmate.classroom.domain.exception.ClassroomAccessDeniedException;
import com.ems.teachmate.classroom.domain.exception.ClassroomNotFoundException;
import com.ems.teachmate.classroom.domain.model.Classroom;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.ClassroomEntity;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.ClassroomMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaClassroomRepository;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaClassroomStore implements ClassroomStore {
  private final JpaClassroomRepository repository;
  private final ClassroomMapper mapper;
  private final jakarta.persistence.EntityManager entityManager;

  public long countActive(UUID workspaceId) {
    return ((Number)
            entityManager
                .createNativeQuery(
                    "SELECT count(*) FROM classroom.classrooms WHERE workspace_id=:workspace AND status='ACTIVE'")
                .setParameter("workspace", workspaceId)
                .getSingleResult())
        .longValue();
  }

  public void lockQuota(TenantContext tenant) {
    entityManager
        .createNativeQuery(
            "SELECT pg_advisory_xact_lock(hashtextextended(cast(:workspace as text),106))")
        .setParameter("workspace", tenant.tenantId().toString())
        .getSingleResult();
  }

  @Override
  public Classroom create(TenantContext tenant, Classroom classroom) {
    if (!tenant.tenantId().equals(classroom.workspaceId()))
      throw new ClassroomAccessDeniedException();
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(classroom)));
  }

  @Override
  public Classroom save(TenantContext tenant, Classroom classroom) {
    if (!tenant.tenantId().equals(classroom.workspaceId()))
      throw new ClassroomAccessDeniedException();
    ClassroomEntity entity =
        repository
            .findByIdAndWorkspaceId(classroom.id(), tenant.tenantId())
            .orElseThrow(ClassroomNotFoundException::new);
    mapper.updateMetadata(classroom, entity);
    return mapper.toDomain(repository.saveAndFlush(entity));
  }

  public List<Classroom> findVisible(TenantContext tenant, UUID accountId) {
    return repository.findVisible(tenant.tenantId(), accountId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<Classroom> findAll(TenantContext tenant) {
    return repository.findByWorkspaceIdOrderByCreatedAtDesc(tenant.tenantId()).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public Optional<Classroom> findById(TenantContext tenant, UUID classroomId) {
    return repository.findByIdAndWorkspaceId(classroomId, tenant.tenantId()).map(mapper::toDomain);
  }

  @Override
  public Map<UUID, ClassroomJoinSummary> joinSummaries(
      TenantContext tenant, List<UUID> classroomIds) {
    if (classroomIds.isEmpty()) return Map.of();
    return repository
        .joinSummaries(tenant.tenantId(), classroomIds, EnrollmentStatus.ACTIVE)
        .stream()
        .collect(Collectors.toMap(ClassroomJoinSummary::classroomId, item -> item));
  }

  @Override
  public boolean joinCodeExists(TenantContext tenant, String joinCode) {
    return repository.existsByJoinCode(joinCode);
  }
}
