package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.identity.domain.model.AccessControlChangeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "access_control_changes", schema = "identity")
@Getter
@Setter
@NoArgsConstructor
public class AccessControlChangeEntity {
  @Id
  @Column(name = "id", nullable = false)
  UUID id;

  @Column(name = "actor_account_id", nullable = false)
  UUID actorAccountId;

  @Enumerated(EnumType.STRING)
  @Column(name = "change_type", nullable = false, length = 40)
  AccessControlChangeType changeType;

  @Column(name = "role_code", nullable = true, length = 32)
  String roleCode;

  @Column(name = "target_account_id", nullable = true)
  UUID targetAccountId;

  @Column(name = "workspace_id", nullable = true)
  UUID workspaceId;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "previous_value", nullable = true, columnDefinition = "jsonb")
  String previousValue;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "new_value", nullable = false, columnDefinition = "jsonb")
  String newValue;

  @Column(name = "changed_at", nullable = false)
  Instant changedAt;
}
