package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** Internal boundary for authenticated telemetry and the submission transaction. */
public interface QuestionUsageRecorder {
  void recordOpened(
      UUID workspaceId,
      UUID attemptId,
      QuestionVersionRef version,
      UUID eventId,
      Instant occurredAt);

  /**
   * The submission service supplies only answered versions after freezing the submission in the
   * same transaction. The caller owns and verifies the transition to SUBMITTED (TM-66).
   */
  void recordAnswered(
      UUID workspaceId,
      UUID attemptId,
      Set<QuestionVersionRef> answeredVersions,
      Instant submittedAt);
}
