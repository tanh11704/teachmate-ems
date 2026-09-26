package com.ems.teachmate.organization.application.port.out;

import com.ems.teachmate.organization.domain.model.Invitation;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvitationStore {
  Invitation save(Invitation invitation);

  List<Invitation> findAllByWorkspaceId(UUID workspaceId);

  Optional<Invitation> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  Optional<Invitation> findBySecretHashesForUpdate(String tokenHash, String codeHash);

  void revokePending(UUID workspaceId, String email, String role, java.time.Instant revokedAt);
}
