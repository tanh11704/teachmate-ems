package com.ems.teachmate.identity.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.identity.application.port.out.WorkspaceStore;
import com.ems.teachmate.identity.domain.model.WorkspaceProfile;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper.WorkspaceMapper;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaWorkspaceRepository;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaWorkspaceStore implements WorkspaceStore {
  private final JpaWorkspaceRepository repository;
  private final WorkspaceMapper mapper;

  @Override
  public WorkspaceProfile create(WorkspaceProfile workspace) {
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(workspace)));
  }

  @Override
  public Map<UUID, WorkspaceProfile> findByIds(Collection<UUID> ids) {
    return repository.findAllById(ids).stream()
        .map(mapper::toDomain)
        .collect(Collectors.toMap(WorkspaceProfile::id, Function.identity()));
  }

  @Override
  public Optional<UUID> platformWorkspaceId() {
    return repository.platformWorkspaceId();
  }
}
