package com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "join_consents", schema = "classroom")
@IdClass(JoinConsentEntity.ConsentId.class)
@Getter
@Setter
@NoArgsConstructor
public class JoinConsentEntity {
  @Id
  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Id
  @Column(name = "student_id", nullable = false)
  private UUID studentId;

  @Column(name = "approved_by", nullable = false)
  private UUID approvedBy;

  @Column(name = "approved_at", nullable = false)
  private Instant approvedAt;

  @Column(name = "revoked_at")
  private Instant revokedAt;

  @Getter
  @Setter
  @NoArgsConstructor
  @EqualsAndHashCode
  public static class ConsentId implements Serializable {
    private UUID workspaceId;
    private UUID studentId;
  }
}
