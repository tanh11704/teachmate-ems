package com.ems.teachmate.guardian.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.guardian.domain.model.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "links", schema = "guardian")
@Getter
@Setter
@NoArgsConstructor
public class GuardianLinkEntity {
  @Id
  @Column(name = "id")
  private UUID id;

  @Column(name = "parent_account_id")
  private UUID parentAccountId;

  @Column(name = "student_account_id")
  private UUID studentAccountId;

  @Column(name = "invitation_id")
  private UUID invitationId;

  @Enumerated(EnumType.STRING)
  @Column(name = "status")
  private GuardianLinkStatus status;

  @Column(name = "linked_at")
  private Instant linkedAt;

  @Column(name = "revoked_at")
  private Instant revokedAt;

  @Column(name = "revoked_by")
  private UUID revokedBy;

  @Column(name = "revoke_reason")
  private String revokeReason;
}
