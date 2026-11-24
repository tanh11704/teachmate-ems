package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.curriculum.domain.model.CurriculumChangeAction;
import com.ems.teachmate.curriculum.domain.model.CurriculumNodeType;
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
@Table(name = "change_log", schema = "curriculum")
@Getter
@Setter
@NoArgsConstructor
public class CurriculumChangeEntity {
  @Id private UUID id;

  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Column(name = "subject_id", nullable = false)
  private UUID subjectId;

  @Enumerated(EnumType.STRING)
  @Column(name = "node_type", nullable = false, length = 16)
  private CurriculumNodeType nodeType;

  @Column(name = "node_id", nullable = false)
  private UUID nodeId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 24)
  private CurriculumChangeAction action;

  @Column(name = "name_before", length = 160)
  private String nameBefore;

  @Column(name = "name_after", length = 160)
  private String nameAfter;

  @Column(name = "parent_before")
  private UUID parentBefore;

  @Column(name = "parent_after")
  private UUID parentAfter;

  @Column(name = "parent_name_before", length = 160)
  private String parentNameBefore;

  @Column(name = "parent_name_after", length = 160)
  private String parentNameAfter;

  @Column(name = "related_node_id")
  private UUID relatedNodeId;

  @Column(name = "related_name", length = 160)
  private String relatedName;

  @Column(name = "actor_id", nullable = false)
  private UUID actorId;

  @Column(name = "occurred_at", nullable = false)
  private Instant occurredAt;
}
