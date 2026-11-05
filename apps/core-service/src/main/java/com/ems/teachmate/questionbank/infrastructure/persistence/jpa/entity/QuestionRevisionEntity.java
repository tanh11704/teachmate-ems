package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.UUID;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "question_revisions", schema = "questionbank")
@IdClass(QuestionRevisionEntity.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class QuestionRevisionEntity {
  @Id
  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Id
  @Column(name = "question_id", nullable = false)
  private UUID questionId;

  @Id
  @Column(name = "version", nullable = false)
  private int version;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "snapshot", nullable = false, columnDefinition = "jsonb")
  private String snapshot;

  @Getter
  @Setter
  @NoArgsConstructor
  @AllArgsConstructor
  @EqualsAndHashCode
  public static class Key implements Serializable {
    private UUID workspaceId;
    private UUID questionId;
    private int version;
  }
}
