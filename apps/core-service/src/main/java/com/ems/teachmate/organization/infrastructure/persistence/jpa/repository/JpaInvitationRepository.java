package com.ems.teachmate.organization.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.organization.domain.model.InvitationStatus;
import com.ems.teachmate.organization.infrastructure.persistence.jpa.entity.InvitationEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaInvitationRepository extends JpaRepository<InvitationEntity, UUID> {
  List<InvitationEntity> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);

  Optional<InvitationEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<InvitationEntity> findByTokenHashOrCodeHash(String tokenHash, String codeHash);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      """
      update InvitationEntity invitation
      set invitation.status = :revoked, invitation.revokedAt = :revokedAt
      where invitation.workspaceId = :workspaceId
        and invitation.email = :email
        and invitation.role = :role
        and invitation.status = :pending
      """)
  int revokePending(
      @Param("workspaceId") UUID workspaceId,
      @Param("email") String email,
      @Param("role") String role,
      @Param("pending") InvitationStatus pending,
      @Param("revoked") InvitationStatus revoked,
      @Param("revokedAt") Instant revokedAt);
}
