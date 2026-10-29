package com.ems.teachmate.guardian.application.port.out;

import com.ems.teachmate.guardian.domain.model.GuardianInvitation;
import java.time.Instant;
import java.util.*;

public interface GuardianInvitationStore {
  void lockStudent(UUID studentId);

  GuardianInvitation save(GuardianInvitation invitation);

  Optional<GuardianInvitation> findBySecretHashes(String tokenHash, String codeHash);

  Optional<GuardianInvitation> findBySecretHashesForUpdate(String tokenHash, String codeHash);

  Optional<GuardianInvitation> findByIdAndStudent(UUID id, UUID studentId);

  Optional<GuardianInvitation> findByIdAndSourceWorkspace(UUID id, UUID workspaceId);

  List<GuardianInvitation> findAllByStudent(UUID studentId);

  List<GuardianInvitation> findAllBySourceWorkspace(UUID workspaceId);

  void revokePending(UUID studentId, String email, Instant now);
}
