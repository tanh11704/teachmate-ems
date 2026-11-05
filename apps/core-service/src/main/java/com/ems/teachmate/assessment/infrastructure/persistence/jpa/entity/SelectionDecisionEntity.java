package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "question_selection_decisions", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
public class SelectionDecisionEntity {
  @Id private UUID id;

  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Column(name = "assessment_id")
  private UUID assessmentId;

  @Column(name = "policy_version")
  private int policyVersion;

  @Column(name = "student_account_id")
  private UUID studentAccountId;

  @Column(name = "requested_count")
  private int requestedCount;

  private int shortfall;

  @Column(name = "target_unseen_count")
  private int targetUnseenCount;

  @Column(name = "ratio_adjusted")
  private boolean ratioAdjusted;

  @Column(name = "excluded_already_seen")
  private int excludedAlreadySeen;

  @Column(name = "excluded_not_previously_incorrect")
  private int excludedNotPreviouslyIncorrect;

  @Column(name = "excluded_within_interval")
  private int excludedWithinInterval;

  @Column(name = "excluded_limit_reached")
  private int excludedLimitReached;

  @Column(name = "decided_at")
  private Instant decidedAt;
}
