package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.application.port.out.ClassroomInvitationStore;
import com.ems.teachmate.classroom.application.query.ClassroomInvitationPage;
import com.ems.teachmate.classroom.application.query.ClassroomInvitationView;
import com.ems.teachmate.classroom.domain.model.ClassroomInvitation;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.ClassroomInvitationMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaClassroomInvitationRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaClassroomInvitationStore implements ClassroomInvitationStore {
  private final JpaClassroomInvitationRepository repository;
  private final ClassroomInvitationMapper mapper;
  private final jakarta.persistence.EntityManager entityManager;

  public Map<UUID, ClassroomInvitation> pending(
      UUID workspaceId, UUID classroomId, Collection<UUID> ids) {
    if (ids.isEmpty()) return Map.of();
    return repository
        .findByWorkspaceIdAndClassroomIdAndStudentIdInAndAcceptedAtIsNullAndRetiredFalse(
            workspaceId, classroomId, ids)
        .stream()
        .map(mapper::toDomain)
        .collect(Collectors.toMap(ClassroomInvitation::studentId, Function.identity()));
  }

  public Optional<ClassroomInvitation> forStudent(UUID id, UUID studentId) {
    return repository
        .findByIdAndStudentId(id, studentId)
        .map(
            entity -> {
              // A pre-lock ownership lookup may have put an older version in the persistence
              // context.
              entityManager.refresh(entity);
              return mapper.toDomain(entity);
            });
  }

  public ClassroomInvitation save(ClassroomInvitation invitation) {
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(invitation)));
  }

  public ClassroomInvitationPage list(UUID studentId, Instant now, int page, int size) {
    Page<ClassroomInvitationView> result =
        repository.inbox(studentId, now, PageRequest.of(page, size));
    return new ClassroomInvitationPage(
        result.getContent(),
        page,
        size,
        result.getTotalElements(),
        result.getTotalPages(),
        result.hasNext());
  }
}
