package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "question_statistics", schema = "questionbank")
@Getter
@Setter
@NoArgsConstructor
public class QuestionStatisticsEntity {
  @Id
  @Column(name = "question_id")
  UUID questionId;

  @Column(name = "sample_size", nullable = false)
  long sampleSize;

  @Column(name = "correct_count", nullable = false)
  long correctCount;

  @Column(name = "correct_rate", nullable = false)
  double correctRate;

  @Column(name = "difficulty_index", nullable = false)
  double difficultyIndex;

  @Column(name = "updated_at", nullable = false)
  Instant updatedAt;
}
