package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.application.port.out.ClassroomStore;
import com.ems.teachmate.classroom.domain.model.Classroom;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.ClassroomMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaClassroomRepository;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaClassroomStore implements ClassroomStore {
  private final JpaClassroomRepository repository;
  private final ClassroomMapper mapper;

  @Override
  public Classroom create(TenantContext tenant, Classroom classroom) {
    if (!tenant.tenantId().equals(classroom.workspaceId()))
      throw new IllegalArgumentException("Không thể lưu lớp học ngoài tenant context.");
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(classroom)));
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
  public boolean joinCodeExists(TenantContext tenant, String joinCode) {
    return repository.existsByJoinCode(joinCode);
  }
}
