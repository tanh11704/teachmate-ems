package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.questionbank.application.command.ApplyQuestionContributionCommand;
import com.ems.teachmate.questionbank.application.port.out.QuestionStatisticsProjection;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
class JpaQuestionStatisticsProjection implements QuestionStatisticsProjection {
  private final EntityManager entityManager;

  @Override
  @Transactional
  public void apply(ApplyQuestionContributionCommand command) {
    lockQuestion(command.questionId());
    entityManager
        .createNativeQuery(
            """
            INSERT INTO questionbank.question_statistic_contributions
              (attempt_id, question_id, eligible, is_correct, score, max_score,
               last_event_version, updated_at)
            VALUES (:attemptId, :questionId, :eligible, :correct, :score, :maxScore,
                    :eventVersion, :updatedAt)
            ON CONFLICT (attempt_id, question_id) DO UPDATE SET
              eligible = EXCLUDED.eligible,
              is_correct = EXCLUDED.is_correct,
              score = EXCLUDED.score,
              max_score = EXCLUDED.max_score,
              last_event_version = EXCLUDED.last_event_version,
              updated_at = EXCLUDED.updated_at
            WHERE question_statistic_contributions.last_event_version < EXCLUDED.last_event_version
            """)
        .setParameter("attemptId", command.attemptId())
        .setParameter("questionId", command.questionId())
        .setParameter("eligible", command.eligible())
        .setParameter("correct", command.correct())
        .setParameter("score", command.score())
        .setParameter("maxScore", command.maxScore())
        .setParameter("eventVersion", command.eventVersion())
        .setParameter("updatedAt", Timestamp.from(command.occurredAt()))
        .executeUpdate();
    rebuild(command.questionId());
  }

  @Override
  @Transactional
  public void rebuildAll() {
    entityManager
        .createNativeQuery(
            """
            INSERT INTO questionbank.question_statistics
              (question_id, sample_size, correct_count, correct_rate, difficulty_index, updated_at)
            SELECT q.id,
                   COUNT(c.attempt_id),
                   COUNT(c.attempt_id) FILTER (WHERE c.is_correct),
                   COALESCE(AVG(CASE WHEN c.is_correct THEN 1.0 ELSE 0.0 END), 0),
                   COALESCE(AVG(CASE WHEN c.is_correct THEN 1.0 ELSE 0.0 END), 0),
                   CURRENT_TIMESTAMP
            FROM questionbank.questions q
            LEFT JOIN questionbank.question_statistic_contributions c
              ON c.question_id = q.id AND c.eligible
            GROUP BY q.id
            ON CONFLICT (question_id) DO UPDATE SET
              sample_size = EXCLUDED.sample_size,
              correct_count = EXCLUDED.correct_count,
              correct_rate = EXCLUDED.correct_rate,
              difficulty_index = EXCLUDED.difficulty_index,
              updated_at = EXCLUDED.updated_at
            """)
        .executeUpdate();
  }

  private void lockQuestion(Object questionId) {
    entityManager
        .createNativeQuery(
            "SELECT id FROM questionbank.questions WHERE id = :questionId FOR UPDATE")
        .setParameter("questionId", questionId)
        .getSingleResult();
  }

  private void rebuild(Object questionId) {
    entityManager
        .createNativeQuery(
            """
            INSERT INTO questionbank.question_statistics
              (question_id, sample_size, correct_count, correct_rate, difficulty_index, updated_at)
            SELECT :questionId,
                   COUNT(*),
                   COUNT(*) FILTER (WHERE is_correct),
                   COALESCE(AVG(CASE WHEN is_correct THEN 1.0 ELSE 0.0 END), 0),
                   COALESCE(AVG(CASE WHEN is_correct THEN 1.0 ELSE 0.0 END), 0),
                   CURRENT_TIMESTAMP
            FROM questionbank.question_statistic_contributions
            WHERE question_id = :questionId AND eligible
            ON CONFLICT (question_id) DO UPDATE SET
              sample_size = EXCLUDED.sample_size,
              correct_count = EXCLUDED.correct_count,
              correct_rate = EXCLUDED.correct_rate,
              difficulty_index = EXCLUDED.difficulty_index,
              updated_at = EXCLUDED.updated_at
            """)
        .setParameter("questionId", questionId)
        .executeUpdate();
  }
}
