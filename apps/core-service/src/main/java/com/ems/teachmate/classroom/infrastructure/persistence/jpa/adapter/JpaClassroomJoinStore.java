package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.application.port.out.ClassroomJoinStore;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.ClassroomMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaClassroomRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaClassroomJoinStore implements ClassroomJoinStore {
  private final JpaClassroomRepository classrooms;
  private final ClassroomMapper mapper;

  @Override
  public Optional<JoinTarget> findByCode(String code) {
    return classrooms.findByJoinCode(code).map(mapper::toJoinTarget);
  }

  @Override
  public Optional<JoinTarget> lockByCode(String code) {
    return classrooms.findByJoinCodeForUpdate(code).map(mapper::toJoinTarget);
  }
}
