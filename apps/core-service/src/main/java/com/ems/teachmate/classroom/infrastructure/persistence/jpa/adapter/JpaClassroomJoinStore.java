package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.application.port.out.ClassroomJoinStore;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.ClassroomMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaClassroomRepository;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaJoinConsentRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaClassroomJoinStore implements ClassroomJoinStore {
  private final JpaClassroomRepository classrooms;
  private final JpaJoinConsentRepository consents;
  private final ClassroomMapper mapper;

  @Override
  public Optional<JoinTarget> lockByCode(String code) {
    return classrooms.findByJoinCodeForUpdate(code).map(mapper::toJoinTarget);
  }

  @Override
  public boolean hasConsent(UUID workspaceId, UUID studentId) {
    return consents.existsByWorkspaceIdAndStudentIdAndRevokedAtIsNull(workspaceId, studentId);
  }
}
