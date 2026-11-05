package com.ems.teachmate.organization.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.organization.application.port.out.InvitationStore;
import com.ems.teachmate.organization.domain.model.Invitation;
import com.ems.teachmate.organization.domain.model.InvitationStatus;
import com.ems.teachmate.organization.infrastructure.persistence.jpa.mapper.InvitationMapper;
import com.ems.teachmate.organization.infrastructure.persistence.jpa.repository.JpaInvitationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaInvitationStore implements InvitationStore {
  private final JpaInvitationRepository repository;
  private final InvitationMapper mapper;

  @Override
  public Invitation save(Invitation invitation) {
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(invitation)));
  }

  @Override
  public List<Invitation> findAllByWorkspaceId(UUID workspaceId) {
    return repository.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public Optional<Invitation> findByIdAndWorkspaceId(UUID id, UUID workspaceId) {
    return repository.findByIdAndWorkspaceId(id, workspaceId).map(mapper::toDomain);
  }

  @Override
  public Optional<Invitation> findBySecretHashesForUpdate(String tokenHash, String codeHash) {
    return repository.findByTokenHashOrCodeHash(tokenHash, codeHash).map(mapper::toDomain);
  }

  @Override
  public void revokePending(UUID workspaceId, String email, String role, Instant revokedAt) {
    repository.revokePending(
        workspaceId, email, role, InvitationStatus.PENDING, InvitationStatus.REVOKED, revokedAt);
  }
}
