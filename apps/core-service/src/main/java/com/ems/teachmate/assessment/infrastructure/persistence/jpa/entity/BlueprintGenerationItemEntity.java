package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "blueprint_generation_items", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
@IdClass(BlueprintGenerationItemEntity.Key.class)
public class BlueprintGenerationItemEntity {
  @Id
  @Column(name = "generation_id")
  private UUID generationId;

  @Id
  @Column(name = "position")
  private int position;

  @Column(name = "cell_position")
  private int cellPosition;

  @Column(name = "question_id")
  private UUID questionId;

  @Column(name = "question_version")
  private int questionVersion;

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Key implements Serializable {
    private UUID generationId;
    private int position;
  }
}
