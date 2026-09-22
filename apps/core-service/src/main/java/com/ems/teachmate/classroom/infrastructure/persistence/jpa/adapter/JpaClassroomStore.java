package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.application.port.out.ClassroomStore;
import com.ems.teachmate.classroom.domain.model.Classroom;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.ClassroomMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaClassroomRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaClassroomStore implements ClassroomStore {
  private final JpaClassroomRepository repository;
  private final ClassroomMapper mapper;

  @Override
  public Classroom create(Classroom classroom) {
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(classroom)));
  }

  @Override
  public List<Classroom> findByWorkspaceId(UUID workspaceId) {
    return repository.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public boolean joinCodeExists(String joinCode) {
    return repository.existsByJoinCode(joinCode);
  }
}
