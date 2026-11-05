package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.assessment.domain.model.RepetitionPolicy.RepetitionMode;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "policy_snapshots", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
public class PolicySnapshotEntity {
  @Enumerated(EnumType.STRING)
  @Column(name = "repetition_mode", nullable = false)
  private RepetitionMode repetitionMode;

  @Column(name = "repetition_unseen_percent")
  private Integer repetitionUnseenPercent;

  @Column(name = "min_reuse_interval_days")
  private Integer minReuseIntervalDays;

  @Column(name = "max_exposures_per_student")
  private Integer maxExposuresPerStudent;

  @Id private UUID id;

  @Column(name = "assessment_id", nullable = false)
  private UUID assessmentId;

  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Column(nullable = false)
  private int version;

  @Column(name = "duration_seconds", nullable = false)
  private int durationSeconds;

  @Column(name = "max_attempts", nullable = false)
  private int maxAttempts;

  @Enumerated(EnumType.STRING)
  @Column(name = "feedback_release_mode", nullable = false)
  private AssessmentPolicy.FeedbackReleaseMode feedbackReleaseMode;

  @Enumerated(EnumType.STRING)
  @Column(name = "feedback_detail_level", nullable = false)
  private AssessmentPolicy.FeedbackDetailLevel feedbackDetailLevel;

  @Column(name = "shuffle_questions", nullable = false)
  private boolean shuffleQuestions;

  @Column(name = "shuffle_answers", nullable = false)
  private boolean shuffleAnswers;

  @Column(name = "opens_at", nullable = false)
  private Instant opensAt;

  @Column(name = "closes_at", nullable = false)
  private Instant closesAt;

  @Column(name = "reconnect_grace_seconds", nullable = false)
  private int reconnectGraceSeconds;

  @Column(name = "created_by", nullable = false)
  private UUID createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;
}
