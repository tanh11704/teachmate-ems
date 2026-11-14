package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.assessment.domain.model.BlueprintLevel;
import jakarta.persistence.*;
import java.io.Serializable;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "blueprint_generation_cells", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
@IdClass(BlueprintGenerationCellEntity.Key.class)
public class BlueprintGenerationCellEntity {
  @Id
  @Column(name = "generation_id")
  private UUID generationId;

  @Id
  @Column(name = "position")
  private int position;

  @Column(name = "concept_id")
  private UUID conceptId;

  @Enumerated(EnumType.STRING)
  @Column(name = "cognitive_level")
  private BlueprintLevel level;

  @Column(name = "requested")
  private int requested;

  @Column(name = "available")
  private int available;

  @Column(name = "selected")
  private int selected;

  @Column(name = "shortfall")
  private int shortfall;

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Key implements Serializable {
    private UUID generationId;
    private int position;
  }
}
