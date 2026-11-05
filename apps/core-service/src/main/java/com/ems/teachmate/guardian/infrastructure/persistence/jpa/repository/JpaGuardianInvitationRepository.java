package com.ems.teachmate.guardian.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.guardian.infrastructure.persistence.jpa.entity.GuardianInvitationEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface JpaGuardianInvitationRepository
    extends JpaRepository<GuardianInvitationEntity, UUID> {
  Optional<GuardianInvitationEntity> findByTokenHashOrCodeHash(String tokenHash, String codeHash);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select i from GuardianInvitationEntity i where i.tokenHash=:tokenHash or i.codeHash=:codeHash")
  Optional<GuardianInvitationEntity> lockByHashes(String tokenHash, String codeHash);

  Optional<GuardianInvitationEntity> findByIdAndStudentAccountId(UUID id, UUID studentAccountId);

  Optional<GuardianInvitationEntity> findByIdAndSourceWorkspaceId(UUID id, UUID sourceWorkspaceId);

  List<GuardianInvitationEntity> findByStudentAccountIdOrderByCreatedAtDescIdDesc(
      UUID studentAccountId);

  List<GuardianInvitationEntity> findBySourceWorkspaceIdOrderByCreatedAtDescIdDesc(
      UUID sourceWorkspaceId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "update GuardianInvitationEntity i set i.status=com.ems.teachmate.guardian.domain.model.GuardianInvitationStatus.REVOKED,i.revokedAt=:now where i.studentAccountId=:studentId and i.parentEmail=:email and i.status=com.ems.teachmate.guardian.domain.model.GuardianInvitationStatus.PENDING")
  void revokePending(UUID studentId, String email, Instant now);
}
