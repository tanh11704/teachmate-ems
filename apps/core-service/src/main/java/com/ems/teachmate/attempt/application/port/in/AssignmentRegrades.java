package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.attempt.application.port.in.AssignmentResults.Student;
import com.ems.teachmate.attempt.application.query.ResultAnswer;
import com.ems.teachmate.attempt.domain.model.Regrade.Change;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AssignmentRegrades {
  Preview preview(
      TenantContext tenant,
      UUID assessmentId,
      UUID assignmentId,
      UUID questionId,
      int correctedVersion);

  Action regrade(
      TenantContext tenant,
      UUID assessmentId,
      UUID assignmentId,
      UUID questionId,
      int correctedVersion,
      String reason);

  History history(TenantContext tenant, UUID assessmentId, UUID assignmentId);

  record Preview(
      UUID questionId,
      int fromVersion,
      int toVersion,
      ResultAnswer oldKey,
      ResultAnswer newKey,
      int affectedCount,
      int changedCount,
      int unchangedCount,
      List<PreviewRow> attempts) {}

  record PreviewRow(
      UUID attemptId,
      Student student,
      BigDecimal oldScore,
      BigDecimal newScore,
      ScoringStatus oldStatus,
      ScoringStatus newStatus,
      boolean changed) {}

  record Receipt(
      UUID regradeId,
      UUID assignmentId,
      UUID publicationId,
      UUID questionId,
      int fromVersion,
      int toVersion,
      String reason,
      UUID actorId,
      Instant createdAt,
      int affectedCount,
      int changedCount,
      int unchangedCount) {}

  record Action(Receipt receipt, boolean created) {}

  record History(List<HistoryEntry> regrades) {}

  record HistoryEntry(Receipt receipt, String actorDisplayName, List<Change> changes) {}
}
