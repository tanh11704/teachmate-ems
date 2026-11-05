package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.SelectionDecisionEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;

public interface SelectionDecisionRepository extends Repository<SelectionDecisionEntity, UUID> {
  @Modifying
  @Query(
      value =
          """
      INSERT INTO assessment.question_selection_decisions
        (id, workspace_id, assessment_id, policy_version, student_account_id, requested_count,
         shortfall, target_unseen_count, ratio_adjusted, excluded_already_seen,
         excluded_not_previously_incorrect, excluded_within_interval, excluded_limit_reached, decided_at)
      VALUES (:#{#row.id}, :tenantId, :#{#row.assessmentId}, :#{#row.policyVersion}, :#{#row.studentAccountId},
         :#{#row.requestedCount}, :#{#row.shortfall}, :#{#row.targetUnseenCount}, :#{#row.ratioAdjusted},
         :#{#row.excludedAlreadySeen}, :#{#row.excludedNotPreviouslyIncorrect}, :#{#row.excludedWithinInterval},
         :#{#row.excludedLimitReached}, :#{#row.decidedAt})
      """,
      nativeQuery = true)
  void append(UUID tenantId, SelectionDecisionEntity row);

  @Modifying
  @Query(
      value =
          """
      INSERT INTO assessment.question_selection_decision_items (decision_id, position, question_id, reason)
      SELECT id, :position, :questionId, :reason FROM assessment.question_selection_decisions
      WHERE workspace_id = :tenantId AND id = :decisionId
      """,
      nativeQuery = true)
  void appendItem(UUID tenantId, UUID decisionId, int position, UUID questionId, String reason);
}
