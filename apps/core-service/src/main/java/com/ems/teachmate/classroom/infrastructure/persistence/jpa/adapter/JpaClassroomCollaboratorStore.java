package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.application.port.out.ClassroomCollaboratorStore;
import com.ems.teachmate.classroom.application.query.CollaborationInvitationEntry;
import com.ems.teachmate.classroom.domain.model.ClassroomCollaborator;
import com.ems.teachmate.classroom.domain.model.CollaboratorRole;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.ClassroomCollaboratorEntity;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.ClassroomCollaboratorMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaClassroomCollaboratorRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaClassroomCollaboratorStore implements ClassroomCollaboratorStore {
  private final JpaClassroomCollaboratorRepository repository;
  private final ClassroomCollaboratorMapper mapper;
  private final EntityManager entityManager;

  public int revokeLiveForAccount(UUID workspaceId, UUID accountId, UUID actorId, Instant now) {
    return repository.revokeLiveForAccount(workspaceId, accountId, actorId, now);
  }

  public ClassroomCollaborator create(ClassroomCollaborator row) {
    return save(row);
  }

  public ClassroomCollaborator save(ClassroomCollaborator row) {
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(row)));
  }

  private ClassroomCollaborator fresh(ClassroomCollaboratorEntity entity) {
    entityManager.refresh(entity);
    return mapper.toDomain(entity);
  }

  public Optional<ClassroomCollaborator> findInClass(UUID ws, UUID cls, UUID id) {
    return repository.findByWorkspaceIdAndClassroomIdAndId(ws, cls, id).map(this::fresh);
  }

  public Optional<ClassroomCollaborator> findForAccount(UUID ws, UUID id, UUID acc) {
    return repository.findByWorkspaceIdAndIdAndAccountId(ws, id, acc).map(this::fresh);
  }

  public Optional<ClassroomCollaborator> findLive(UUID ws, UUID cls, UUID acc) {
    return repository.live(ws, cls, acc).map(this::fresh);
  }

  public Optional<CollaboratorRole> activeRole(UUID ws, UUID cls, UUID acc) {
    return Optional.ofNullable(activeRoles(ws, acc, List.of(cls)).get(cls));
  }

  public Map<UUID, CollaboratorRole> activeRoles(UUID ws, UUID acc, List<UUID> ids) {
    if (ids.isEmpty()) return Map.of();
    return repository.active(ws, acc, ids).stream()
        .collect(
            Collectors.toMap(
                ClassroomCollaboratorEntity::getClassroomId, ClassroomCollaboratorEntity::getRole));
  }

  public List<ClassroomCollaborator> listForClass(UUID ws, UUID cls, Instant now) {
    return repository.forClass(ws, cls, now).stream().map(mapper::toDomain).toList();
  }

  public InboxPage inbox(UUID ws, UUID acc, Instant now, int page, int size) {
    Page<CollaborationInvitationEntry> result =
        repository.inbox(ws, acc, now, PageRequest.of(page, size));
    return new InboxPage(
        result.getContent(), result.getTotalElements(), result.getTotalPages(), result.hasNext());
  }

  public void expireStale(UUID ws, UUID cls, UUID acc, Instant now) {
    repository.expireStale(ws, cls, acc, now);
  }
}
