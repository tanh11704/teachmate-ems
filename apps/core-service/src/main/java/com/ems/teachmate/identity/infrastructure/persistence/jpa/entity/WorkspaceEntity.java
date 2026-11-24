package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.identity.domain.model.WorkspaceStatus;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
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

@Entity
@Table(name = "workspaces", schema = "organization")
@Getter
@Setter
@NoArgsConstructor
public class WorkspaceEntity {
  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  WorkspaceStatus status = WorkspaceStatus.ACTIVE;

  @Id UUID id;

  @Column(nullable = false, length = 160)
  String name;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  WorkspaceType type;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;
}
