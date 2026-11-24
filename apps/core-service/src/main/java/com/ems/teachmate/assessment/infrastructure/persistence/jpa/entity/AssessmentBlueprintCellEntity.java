package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.assessment.domain.model.BlueprintLevel;
import jakarta.persistence.*;
import java.io.Serializable;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "assessment_blueprint_cells", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
@IdClass(AssessmentBlueprintCellEntity.Key.class)
public class AssessmentBlueprintCellEntity {
  @Id
  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Id
  @Column(name = "assessment_id")
  private UUID assessmentId;

  @Id
  @Column(name = "blueprint_version")
  private int blueprintVersion;

  @Id
  @Column(name = "position")
  private int position;

  @Column(name = "concept_id")
  private UUID conceptId;

  @Enumerated(EnumType.STRING)
  @Column(name = "cognitive_level")
  private BlueprintLevel level;

  @Column(name = "question_count")
  private int questionCount;

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Key implements Serializable {
    private UUID workspaceId;
    private UUID assessmentId;
    private int blueprintVersion;
    private int position;
  }
}
